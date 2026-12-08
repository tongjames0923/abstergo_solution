import axios from 'axios'
import request from '@/utils/request'
import {getToken} from '@/utils/auth'
import settings from '@/settings'
import i18n from '@/i18n'

/**
 * 上传文件
 * @param {File} file - 待上传的文件
 * @param {string} [objectKey] - 存储对象键，缺省由后端自动生成
 * @param {string} [bucket] - 存储桶，缺省使用默认桶
 * @param {Function} [onProgress] - 浏览器传输进度回调，入参为 0~100 的整数
 * @param {string} [taskId] - 上传任务ID，指定后可通过 getUploadProgress 轮询服务端写入进度
 * @returns {Promise} 上传结果（含对象键与访问地址）
 */
export function uploadObject(file, objectKey, bucket, onProgress, taskId) {
  const formData = new FormData()
  formData.append('file', file)
  if (objectKey) {
    formData.append('objectKey', objectKey)
  }
  if (bucket) {
    formData.append('bucket', bucket)
  }
  if (taskId) {
    formData.append('taskId', taskId)
  }
  return request({
    url: '/private/oss/upload',
    method: 'post',
    data: formData,
    onUploadProgress: e => {
      if (onProgress && e.total) {
        onProgress(Math.round((e.loaded * 100) / e.total))
      }
    }
  })
}

/**
 * 查询上传任务进度（上传请求执行期间由前端轮询）
 * @param {string} taskId - 上传任务ID
 * @returns {Promise} 进度信息：status（RECEIVING 接收中 / STORING 写入中 / SUCCESS 成功 / FAILED 失败）、percentage（0~100）
 */
export function getUploadProgress(taskId) {
  return request({
    url: '/private/oss/upload/progress',
    method: 'get',
    params: { taskId }
  })
}

/**
 * 按前缀分页列举对象
 * @param {Object} params - { prefix, marker, bucket }
 * @returns {Promise} 对象列表（含 nextMarker 与 truncated）
 */
export function listObjects(params) {
  return request({
    url: '/private/oss/list',
    method: 'get',
    params
  })
}

/**
 * 分页查询孤儿对象（只读比对存储与登记台账，不提供删除）
 * @param {Object} params - { prefix, marker, bucket }
 * @returns {Promise} 孤儿对象分页结果（含 objects/truncated/nextMarker）
 */
export function listOrphanObjects(params) {
  return request({
    url: '/private/oss/orphan-objects',
    method: 'get',
    params
  })
}

/**
 * 获取对象元数据
 * @param {string} objectKey - 存储对象键
 * @param {string} [bucket] - 存储桶
 * @returns {Promise} 对象元数据
 */
export function getObjectMetadata(objectKey, bucket) {
  return request({
    url: '/private/oss/metadata',
    method: 'get',
    params: { objectKey, bucket }
  })
}

/**
 * 判断对象是否存在
 * @param {string} objectKey - 存储对象键
 * @param {string} [bucket] - 存储桶
 * @returns {Promise} 是否存在
 */
export function existObject(objectKey, bucket) {
  return request({
    url: '/private/oss/exist',
    method: 'get',
    params: { objectKey, bucket }
  })
}

/**
 * 生成预签名访问地址
 * @param {Object} params - { objectKey, type: DOWNLOAD|UPLOAD, expirationSeconds, bucket }
 * @returns {Promise} 预签名地址
 */
export function getPresignedUrl(params) {
  return request({
    url: '/private/oss/presigned-url',
    method: 'get',
    params
  })
}

/**
 * 删除单个对象
 * @param {string} objectKey - 存储对象键
 * @param {string} [bucket] - 存储桶
 * @returns {Promise} 操作结果
 */
export function deleteObject(objectKey, bucket) {
  return request({
    url: '/private/oss',
    method: 'delete',
    params: { objectKey, bucket }
  })
}

/**
 * 批量删除对象
 * @param {string[]} objectKeys - 存储对象键列表
 * @param {string} [bucket] - 存储桶
 * @returns {Promise} 操作结果
 */
export function deleteObjects(objectKeys, bucket) {
  return request({
    url: '/private/oss/batch',
    method: 'delete',
    params: { bucket },
    data: objectKeys
  })
}

/**
 * 下载对象
 * <p>
 * 优先通过预签名地址触发浏览器原生下载（由浏览器下载器接管进度展示），
 * 预签名获取失败时回退为携带鉴权头的 Blob 下载
 * </p>
 * @param {string} objectKey - 存储对象键
 * @param {string} [bucket] - 存储桶
 * @returns {Promise} 下载结果
 */
export function downloadObject(objectKey, bucket) {
  const params = { objectKey, type: 'DOWNLOAD', expirationSeconds: 300 }
  if (bucket) {
    params.bucket = bucket
  }
  return getPresignedUrl(params).then(res => {
    const presignedUrl = res.data
    if (!presignedUrl) {
      return Promise.reject(new Error('presigned url empty'))
    }
    // 隐藏 iframe 加载预签名地址，浏览器识别为附件后直接接管下载；
    // 相比 window.open 不会弹出空白新页，也不影响当前页面
    const iframe = document.createElement('iframe')
    iframe.style.display = 'none'
    iframe.src = presignedUrl
    document.body.appendChild(iframe)
    setTimeout(() => {
      document.body.removeChild(iframe)
    }, 60000)
  }).catch(() => downloadObjectViaBlob(objectKey, bucket))
}

/**
 * 构造公开下载码的免认证短链（nginx 将 /d/{code} 映射到后端公开下载接口）
 * <p>
 * 返回带当前站点域名的完整 URL，复制后可直接对外分享；不依赖 VUE_APP_BASE_API，
 * 因此 staging 等环境前缀不同也不会生成失效链接。下载码为 URL 安全 Base64（[A-Za-z0-9_-]），可安全作为路径段。
 * </p>
 * @param {string} code - 下载唯一码
 * @returns {string} 完整公开下载短链
 */
export function buildPublicDownloadUrl(code) {
  const origin = typeof window === 'undefined' ? '' : window.location.origin
  return origin + '/d/' + encodeURIComponent(code)
}

/**
 * 创建公开下载码（code 缺省时由后端自动生成）
 * @param {Object} data - { objectKey, code?, bucket?, expireSeconds?, remark? }
 * @returns {Promise} 创建成功的下载码信息
 */
export function saveDownloadCode(data) {
  return request({
    url: '/private/oss/download-code/save',
    method: 'post',
    data
  })
}

/**
 * 按码查询下载码信息
 * @param {string} code - 下载唯一码
 * @returns {Promise} 下载码信息
 */
export function getDownloadCode(code) {
  return request({
    url: `/private/oss/download-code/get/${code}`,
    method: 'get'
  })
}

/**
 * 更新下载码（续期/改备注），待更新的码由请求体承载
 * @param {Object} data - { code, expireSeconds?, remark? }
 * @returns {Promise} 操作结果
 */
export function updateDownloadCode(data) {
  return request({
    url: '/private/oss/download-code/update',
    method: 'post',
    data
  })
}

/**
 * 置换下载码关联的文件（下载码保持不变）
 * @param {Object} data - { code, objectKey, bucket? }
 * @returns {Promise} 置换结果（旧桶、旧对象键与置换后的下载码信息）
 */
export function replaceDownloadCodeFile(data) {
  return request({
    url: '/private/oss/download-code/replaceFile',
    method: 'post',
    data
  })
}

/**
 * 删除下载码
 * @param {string} code - 下载唯一码
 * @returns {Promise} 操作结果
 */
export function deleteDownloadCode(code) {
  return request({
    url: `/private/oss/download-code/delete/${code}`,
    method: 'post'
  })
}

/**
 * 分页查询下载码
 * @param {Object} data - 查询条件 { code?, objectKey?, keyword?, status? }
 * @param {number} pageNum - 页码（从1开始）
 * @param {number} pageSize - 每页条数
 * @returns {Promise} 分页结果（total + data）
 */
export function queryDownloadCodePage(data, pageNum, pageSize) {
  return request({
    url: '/private/oss/download-code/query',
    method: 'post',
    params: { pageNum, pageSize },
    data
  })
}

/**
 * 统计下载码概览
 * @returns {Promise} 统计结果（total/valid/expired/permanent）
 */
export function getDownloadCodeStatistics() {
  return request({
    url: '/private/oss/download-code/statistics',
    method: 'get'
  })
}

/**
 * 携带鉴权头以 Blob 方式下载对象（回退通道）
 * @param {string} objectKey - 存储对象键
 * @param {string} [bucket] - 存储桶
 * @returns {Promise} 下载结果
 */
function downloadObjectViaBlob(objectKey, bucket) {
  return axios({
    url: process.env.VUE_APP_BASE_API + '/private/oss/download',
    method: 'get',
    params: { objectKey, bucket },
    responseType: 'blob',
    headers: {
      [settings.tokenHeader]: getToken(),
      'Accept-Language': i18n.locale === 'en' ? 'en_US' : 'zh_CN'
    }
  }).then(response => {
    const key = objectKey.includes('/') ? objectKey.substring(objectKey.lastIndexOf('/') + 1) : objectKey
    const url = window.URL.createObjectURL(new Blob([response.data]))
    const link = document.createElement('a')
    link.href = url
    link.setAttribute('download', key)
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.URL.revokeObjectURL(url)
  })
}

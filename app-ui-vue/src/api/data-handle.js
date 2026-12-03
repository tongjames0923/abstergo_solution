import axios from 'axios'
import request from '@/utils/request'
import {getToken} from '@/utils/auth'
import settings from '@/settings'
import i18n from '@/i18n'

/**
 * 获取数据处理器选项列表
 * @returns {Promise} 处理器选项列表，每项含 id 与 name
 */
export function listHandlers() {
  return request({
    url: '/private/data/handler/list',
    method: 'get'
  })
}

/**
 * 校验数据处理器ID有效性
 * @param {string} handlerId - 处理器ID
 * @returns {Promise} 校验结果：available（是否可用）、source（命中来源：local 本地 / remote 远程）
 */
export function validateHandler(handlerId) {
  return request({
    url: `/private/data/handler/validate/${encodeURIComponent(handlerId)}`,
    method: 'get'
  })
}

/**
 * 上传并解析 CSV 文件
 * @param {string} handlerId - 数据处理器ID
 * @param {File} file - CSV 文件
 * @param {Function} [onProgress] - 上传进度回调，入参为 0~100 的整数
 * @returns {Promise} 解析后的表格数据
 */
/**
 * 下载数据处理器提供的示例模板 CSV
 * @param {string} handlerId - 数据处理器ID
 * @returns {Promise} 下载结果
 */
export function downloadHandlerTemplate(handlerId) {
  return axios({
    url: `${process.env.VUE_APP_BASE_API}/private/data/handler/template/${encodeURIComponent(handlerId)}`,
    method: 'get',
    responseType: 'blob',
    headers: {
      [settings.tokenHeader]: getToken(),
      'Accept-Language': i18n.locale === 'en' ? 'en_US' : 'zh_CN'
    }
  }).then(response => {
    const blob = new Blob([response.data])
    if (blob.type.includes('application/json')) {
      return blob.text().then(text => {
        const result = JSON.parse(text)
        throw new Error(result.message || '模板下载失败')
      })
    }
    const url = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.setAttribute('download', `${handlerId}-template.csv`)
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.URL.revokeObjectURL(url)
  })
}

export function handleCsv(handlerId, file, onProgress) {
  const formData = new FormData()
  formData.append('file', file)
  return request({
    url: `/private/data/handle/csv/${encodeURIComponent(handlerId)}`,
    method: 'post',
    data: formData,
    onUploadProgress: e => {
      if (onProgress && e.total) {
        onProgress(Math.round((e.loaded * 100) / e.total))
      }
    }
  })
}

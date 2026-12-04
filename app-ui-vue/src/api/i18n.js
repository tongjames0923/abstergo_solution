import request from '@/utils/request'

/**
 * 分页查询国际化消息
 *
 * @param {Object} data - 查询条件
 * @param {string} [data.messageKeyEquals] - 消息键精确查询
 * @param {string} [data.messageLocaleEquals] - 语言区域精确查询
 * @param {number} [data.flagEquals] - 状态精确查询
 * @param {number} pageNum - 页码
 * @param {number} pageSize - 每页数量
 * @returns {Promise<Object>} 分页查询结果
 */
export function queryI18nMessages(data, pageNum, pageSize) {
  return request({
    url: '/private/admin/i18n/message/query',
    method: 'post',
    params: {
      pageNum,
      pageSize
    },
    data
  })
}

/**
 * 保存国际化消息（新增或编辑）
 *
 * @param {Object} data - 消息实体
 * @param {number} [data.id] - 消息ID，有ID为更新，无ID为新增
 * @param {string} data.messageKey - 消息键
 * @param {string} data.messageValue - 消息内容
 * @param {string} data.messageLocale - 语言区域
 * @returns {Promise<Object>} 保存结果
 */
export function saveI18nMessage(data) {
  return request({
    url: '/private/admin/i18n/message/save',
    method: 'post',
    data
  })
}

/**
 * 逻辑删除国际化消息
 *
 * @param {number} id - 消息ID
 * @returns {Promise<Object>} 删除结果
 */
export function deleteI18nMessage(id) {
  return request({
    url: `/private/admin/i18n/message/delete/${id}`,
    method: 'post'
  })
}

/**
 * 刷新国际化消息缓存
 * @returns {Promise}
 */
export function refreshI18nMessageCache() {
  return request({
    url: '/private/admin/i18n/message/refresh',
    method: 'post'
  })
}

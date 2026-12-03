const registry = new Map()
let sequence = 0

/**
 * 注册不可序列化的事件处理函数
 *
 * @param {string} id 表单标识
 * @param {string} prop 字段属性名
 * @param {Function} handler 事件处理函数
 * @returns {string} 事件键
 */
export function registerEvent(id, prop, handler) {
  if (typeof handler !== 'function') {
    return ''
  }
  sequence += 1
  const key = `fc:${id || 'anonymous'}:${prop || 'field'}:${sequence}`
  registry.set(key, handler)
  return key
}

/**
 * 按事件键还原处理函数
 *
 * @param {string} key 事件键
 * @returns {Function|null} 处理函数
 */
export function resolveEvent(key) {
  if (!key) {
    return null
  }
  return registry.get(key) || null
}

/**
 * 移除指定事件处理函数
 *
 * @param {string} key 事件键
 * @returns {void}
 */
export function unregisterEvent(key) {
  registry.delete(key)
}

/**
 * 清空全部事件处理函数
 *
 * @returns {void}
 */
export function clearEvents() {
  registry.clear()
}

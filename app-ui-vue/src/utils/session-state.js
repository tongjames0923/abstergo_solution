/**
 * 会话失效状态与推送关闭回调登记（无依赖叶子模块）
 * <p>
 * request 响应拦截器置位后，后续响应直接失败，不再进入 token 刷新/重登流程；
 * push 模块启动时登记关闭回调，由本模块调停关闭心跳与重连。
 * 两者经本叶子模块解耦，避免 request 直接 import @/push 形成
 * request → @/push → sse-client → api/push → request 循环依赖。
 * </p>
 */

let sessionExpired = false
let pushCloseHandler = null

/**
 * 标记会话失效，并调停关闭推送连接
 */
export function markSessionExpired() {
  sessionExpired = true
  if (typeof pushCloseHandler === 'function') {
    pushCloseHandler()
  }
}

/**
 * 会话是否已失效
 * @returns {boolean} 已失效返回 true
 */
export function isSessionExpired() {
  return sessionExpired
}

/**
 * 登记推送关闭回调（push 模块初始化时调用，重复登记以后者为准）
 * @param {Function} handler 关闭回调
 */
export function registerPushCloseHandler(handler) {
  pushCloseHandler = handler
}

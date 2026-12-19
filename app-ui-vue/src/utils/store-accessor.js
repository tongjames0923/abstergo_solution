/**
 * Store 访问器（无依赖叶子模块）
 * <p>
 * request.js 经本模块延迟取得 store 实例，不再顶层 import '@/store'，
 * 从而切断 request → store → push 模块 → @/push → sse-client → api/push → request 的循环依赖。
 * store 实例由入口在初始化时注入，函数调用期才读取，避免模块求值期取到空值。
 * </p>
 */

let storeInstance = null

/**
 * 注入 store 实例（入口初始化时调用一次）
 * @param {Object} store Vuex store 实例
 */
export function setStore(store) {
  storeInstance = store
}

/**
 * 取得 store 实例
 * @returns {Object} Vuex store 实例
 */
export function getStore() {
  return storeInstance
}

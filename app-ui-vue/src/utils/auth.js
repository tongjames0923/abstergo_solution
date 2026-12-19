import defaultSettings from '@/settings'
import {getRefreshToken} from '@/api/user'

const TokenKey = defaultSettings.tokenCookieKey
const RefreshTokenAcquiredKey = 'REFRESH_TOKEN_ACQUIRED'

// 获取Token - 首先从localStorage获取，如果不存在则从Cookie获取
export function getToken() {
  // 检查是否保存了"记住我"的Token
  const rememberMeToken = localStorage.getItem(TokenKey)
  return rememberMeToken
}

// 设置Token - 根据是否记住我决定存储方式
export function setToken(token, rememberMe = false) {
  localStorage.setItem(TokenKey, token)
  if (rememberMe) {
    getRefreshToken().then(() => {
      localStorage.setItem(RefreshTokenAcquiredKey, 'true')
    }).catch(() => {
      // 获取失败不置位，刷新请求入口据此直接判失效，不发无效刷新
    })
  }
}

/**
 * 是否曾成功发出过刷新令牌获取请求
 * <p>
 * 刷新令牌由后端写入 HttpOnly Cookie，前端无法读取；以 getRefreshToken 请求成功
 * 作为"已获取刷新令牌"的事实依据，比 getRememberMe 的用户勾选状态更准确。
 * </p>
 * @returns {boolean} 已成功获取返回 true
 */
export function hasRefreshTokenAcquired() {
  return localStorage.getItem(RefreshTokenAcquiredKey) === 'true'
}

// 移除Token - 同时清理localStorage和Cookie
export function removeToken() {
  localStorage.removeItem(TokenKey)
  localStorage.removeItem(RefreshTokenAcquiredKey)
}

// 设置记住我的状态
export function setRememberMe(rememberMe) {
  if (rememberMe) {
    localStorage.setItem('REMEMBER_ME', 'true')
  } else {
    localStorage.removeItem('REMEMBER_ME')
  }
}

// 获取记住我的状态
export function getRememberMe() {
  return localStorage.getItem('REMEMBER_ME') === 'true'
}

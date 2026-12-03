import settings from '@/settings'

/**
 * 判断当前配置是否使用 form-create 引擎
 *
 * @param {string} configName 配置标识
 * @param {Object} config 表单配置
 * @param {string} engineOverride 显式引擎覆盖
 * @param {Object} options 附加判断条件
 * @returns {boolean} 是否使用新引擎
 */
export function shouldUseFc(configName, config, engineOverride, options = {}) {
  if (options.hasLayoutSlots === true) {
    return false
  }
  if (engineOverride === 'legacy') {
    return false
  }
  if (engineOverride === 'form-create') {
    return true
  }
  if (!settings.formCreateEnabled) {
    return false
  }
  const key = String(configName || '')
  const keys = Array.isArray(settings.formCreateConfigKeys) ? settings.formCreateConfigKeys.map(String) : []
  if (!key || keys.indexOf(key) === -1) {
    return false
  }
  const marker = config && config.props ? config.props.__fc : null
  return !!(marker && marker.schemaVersion === 'fc-v2' && marker.engine === 'form-create')
}

/**
 * 判断新引擎异常时是否回退旧渲染器
 *
 * @returns {boolean} 是否回退
 */
export function shouldFallback() {
  return settings.formCreateFallbackOnError !== false
}

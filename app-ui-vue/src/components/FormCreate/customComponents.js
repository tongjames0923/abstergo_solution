import formCreate from '@form-create/element-ui'
import DynamicOptions from '@/components/DynamicOptions/index.vue'
import UrlImage from '@/components/UrlImage/index.vue'

const registered = new Set()
const BUILTIN_TYPES = new Set([
  'input',
  'inputNumber',
  'select',
  'checkbox',
  'radio',
  'switch',
  'datePicker',
  'timePicker',
  'cascader',
  'colorPicker',
  'rate',
  'slider',
  'upload',
  'tree',
  'hidden',
  'group',
  'subForm',
  'span',
  'div'
])

/**
 * 注册旧渲染器已有的自定义字段组件
 *
 * @returns {void}
 */
export function ensureBuiltinComponents() {
  if (registered.has('dynamic-options') || typeof formCreate.component !== 'function') {
    return
  }
  formCreate.component('dynamic-options', DynamicOptions)
  formCreate.component('url-image', UrlImage)
  registered.add('dynamic-options')
  registered.add('url-image')
}

/**
 * 注册调用方传入的自定义组件
 *
 * @param {Object} map 字段类型到组件的映射
 * @returns {void}
 */
export function registerCustomComponents(map) {
  ensureBuiltinComponents()
  if (!map) {
    return
  }
  Object.keys(map).forEach(name => {
    if (!name || registered.has(name) || typeof formCreate.component !== 'function') {
      return
    }
    formCreate.component(name, map[name])
    registered.add(name)
  })
}

/**
 * 将规则中未注册的类型降级为输入框，并返回告警码
 *
 * @param {Array<Object>} rule form-create 规则数组
 * @returns {Array<Object>} 告警列表
 */
export function normalizeRuleTypes(rule) {
  ensureBuiltinComponents()
  const warnings = []
  if (!Array.isArray(rule)) {
    return warnings
  }
  rule.forEach(item => {
    if (!item || !item.type || BUILTIN_TYPES.has(item.type) || registered.has(item.type)) {
      return
    }
    const rawType = item.type
    item.type = 'input'
    item.props = item.props || {}
    warnings.push({ code: 'unregisteredComponent', type: rawType })
  })
  return warnings
}

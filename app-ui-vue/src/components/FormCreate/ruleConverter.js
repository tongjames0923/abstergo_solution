import {registerEvent, resolveEvent} from './eventRegistry'

const TYPE_ALIASES = {
  input: 'input',
  select: 'select',
  'date-range': 'datePicker',
  datePicker: 'datePicker',
  'dynamic-options': 'dynamic-options',
  'url-image': 'url-image',
  urlImage: 'url-image',
  custom: 'custom'
}

const KNOWN_TYPES = new Set(Object.keys(TYPE_ALIASES).concat([
  'inputNumber',
  'checkbox',
  'radio',
  'switch',
  'timePicker',
  'cascader',
  'rate',
  'slider',
  'upload',
  'hidden'
]))

const RESPONSIVE_KEYS = ['xs', 'sm', 'md', 'lg', 'xl']

/**
 * 复制可序列化数据，函数与 undefined 会被丢弃
 *
 * @param {*} value 任意输入
 * @returns {*} 可序列化副本
 */
function cloneSerializable(value) {
  if (typeof value === 'function' || value === undefined) {
    return undefined
  }
  if (Array.isArray(value)) {
    return value.map(cloneSerializable).filter(item => item !== undefined)
  }
  if (value && typeof value === 'object') {
    const result = {}
    Object.keys(value).forEach(key => {
      const cloned = cloneSerializable(value[key])
      if (cloned !== undefined) {
        result[key] = cloned
      }
    })
    return result
  }
  return value
}

/**
 * 计算规则哈希，作为转换结果缓存键
 *
 * @param {Array<Object>} rule form-create 规则数组
 * @returns {string} 哈希字符串
 */
export function hashRule(rule) {
  const text = JSON.stringify(rule || [])
  let hash = 5381
  for (let i = 0; i < text.length; i += 1) {
    hash = ((hash << 5) + hash + text.charCodeAt(i)) | 0
  }
  return `h${Math.abs(hash).toString(36)}`
}

/**
 * 生成表单全局配置
 *
 * @param {Object} source 旧配置或规则信封
 * @returns {Object} 全局配置
 */
function defaultOption(source) {
  const props = source && source.props ? source.props : {}
  return {
    submitBtn: false,
    resetBtn: false,
    form: {
      labelWidth: props.labelWidth || (source && source.labelWidth) || '100px'
    },
    expandable: source ? source.expandable !== false : true,
    expanded: source ? source.expanded !== false : true,
    gutter: props.gutter !== undefined ? props.gutter : (source && source.gutter),
    span: props.span !== undefined ? props.span : (source && source.span)
  }
}

/**
 * 构建字段栅格配置
 *
 * @param {Object} field 旧字段配置
 * @param {Object} config 旧表单配置
 * @param {string} type 新引擎字段类型
 * @returns {Object} 栅格配置
 */
function buildCol(field, config, type) {
  const globalResponsive = config && config.responsive ? config.responsive : {}
  const fieldResponsive = field && field.responsive ? field.responsive : {}
  const col = Object.assign({ xs: 24, sm: 12, md: 8, lg: 8, xl: 6 }, globalResponsive, fieldResponsive)
  if (field && field.span !== undefined) {
    col.span = field.span
  } else if (config && config.span !== undefined) {
    col.span = config.span
  } else {
    col.span = 8
  }
  if (type === 'url-image') {
    RESPONSIVE_KEYS.forEach(key => {
      col[key] = 24
    })
    col.span = 24
  }
  return col
}

/**
 * 从已带标记的配置中还原规则信封
 *
 * @param {Object} source 配置对象
 * @returns {Object|null} 规则信封
 */
function existingEnvelope(source) {
  if (source && source.schemaVersion === 'fc-v2' && Array.isArray(source.rule)) {
    return {
      schemaVersion: 'fc-v2',
      engine: 'form-create',
      id: String(source.id || ''),
      title: source.title || '',
      rule: source.rule,
      option: source.option || defaultOption(source),
      legacyConfig: source.legacyConfig || cloneSerializable(source),
      meta: source.meta || { ruleHash: hashRule(source.rule), warnings: [] }
    }
  }
  const marker = source && source.props ? source.props.__fc : null
  if (marker && Array.isArray(marker.rule)) {
    return {
      schemaVersion: 'fc-v2',
      engine: 'form-create',
      id: String(source.id || ''),
      title: source.title || '',
      rule: marker.rule,
      option: marker.option || defaultOption(source),
      legacyConfig: cloneSerializable(source),
      meta: { ruleHash: marker.ruleHash || hashRule(marker.rule), warnings: [] }
    }
  }
  return null
}

/**
 * 把旧字段配置转换为新引擎规则信封
 *
 * @param {Object} config 旧表单配置
 * @param {Object} context 转换上下文
 * @returns {Object} 规则信封
 */
export function toFcRule(config, context = {}) {
  const source = config || {}
  const existing = existingEnvelope(source)
  if (existing) {
    return existing
  }

  const id = String(context.id || source.id || context.configName || '')
  const fields = Array.isArray(source.fields) ? source.fields : []
  const warnings = []
  const rule = fields.map(field => {
    const rawType = field && field.type ? field.type : 'input'
    const type = TYPE_ALIASES[rawType] || rawType
    const props = cloneSerializable(field && field.props ? field.props : {}) || {}
    if (type === 'datePicker') {
      props.type = 'daterange'
    }
    if (!KNOWN_TYPES.has(rawType)) {
      warnings.push({ code: 'unregisteredComponent', type: rawType })
    }
    const item = {
      type,
      field: field ? field.prop : undefined,
      title: field ? (field.label || field.prop || '') : '',
      value: undefined,
      props,
      col: buildCol(field, source, type),
      wrap: cloneSerializable(field && field.itemProps ? field.itemProps : {}) || {},
      on: {},
      __fc: {
        legacyType: rawType,
        advanced: {
          span: field ? field.span : undefined,
          responsive: cloneSerializable(field && field.responsive ? field.responsive : {}) || {},
          itemProps: cloneSerializable(field && field.itemProps ? field.itemProps : {}) || {}
        }
      }
    }
    if (field && typeof field.onChange === 'function') {
      item.__fc.onChangeKey = registerEvent(id, field.prop, field.onChange)
    }
    return item
  })

  return {
    schemaVersion: 'fc-v2',
    engine: 'form-create',
    id,
    title: context.title || source.title || '',
    rule,
    option: defaultOption(source),
    legacyConfig: cloneSerializable(source) || {},
    meta: { ruleHash: hashRule(rule), warnings }
  }
}

/**
 * 从规则数组构建规则信封，供设计器产出使用
 *
 * @param {Array<Object>} rule 设计器生成的规则
 * @param {Object} context 设计器上下文
 * @returns {Object} 规则信封
 */
export function fromFcRule(rule, context = {}) {
  const sourceRule = Array.isArray(rule) ? rule : []
  return {
    schemaVersion: 'fc-v2',
    engine: 'form-create',
    id: String(context.id || ''),
    title: context.title || '',
    rule: sourceRule,
    option: context.option || defaultOption({}),
    legacyConfig: legacyConfigFromRule(sourceRule, context),
    meta: { ruleHash: hashRule(sourceRule), warnings: [] }
  }
}

/**
 * 从规则数组还原旧字段配置
 *
 * @param {Array<Object>} rule 规则数组
 * @param {Object} context 上下文
 * @returns {Object} 旧表单配置
 */
function legacyConfigFromRule(rule, context) {
  const option = context.option || defaultOption({})
  const fields = rule.map(item => {
    const props = cloneSerializable(item.props || {}) || {}
    if (item.type === 'datePicker' && props.type === 'daterange') {
      delete props.type
    }
    const extra = item.__fc || {}
    const advanced = extra.advanced || {}
    const responsive = advanced.responsive || pickResponsive(item.col) || {}
    return {
      prop: item.field,
      label: item.title,
      type: extra.legacyType || item.type,
      props,
      itemProps: cloneSerializable(advanced.itemProps || item.wrap || {}) || {},
      span: advanced.span !== undefined ? advanced.span : (item.col ? item.col.span : undefined),
      responsive: cloneSerializable(responsive) || {}
    }
  })
  return {
    id: context.id,
    title: context.title || '',
    expandable: option.expandable !== false,
    expanded: option.expanded !== false,
    labelWidth: option.form && option.form.labelWidth ? option.form.labelWidth : '100px',
    gutter: option.gutter || 20,
    span: option.span || 8,
    fields
  }
}

/**
 * 提取规则中的响应式跨度
 *
 * @param {Object} col 栅格配置
 * @returns {Object} 响应式跨度
 */
function pickResponsive(col) {
  if (!col) {
    return {}
  }
  const result = {}
  RESPONSIVE_KEYS.forEach(key => {
    if (col[key] !== undefined) {
      result[key] = col[key]
    }
  })
  return result
}

/**
 * 取得规则信封对应的旧配置
 *
 * @param {Object} envelope 规则信封
 * @returns {Object} 旧表单配置
 */
export function toLegacyConfig(envelope) {
  if (!envelope) {
    return {}
  }
  return envelope.legacyConfig || legacyConfigFromRule(envelope.rule || [], envelope)
}

/**
 * 生成可持久化配置，版本标记与规则快照写入 props.__fc
 *
 * @param {Object} envelope 规则信封
 * @param {Object} originalConfig 原始配置
 * @returns {Object} 可持久化配置
 */
export function createPersistableConfig(envelope, originalConfig) {
  const base = cloneSerializable(originalConfig || (envelope && envelope.legacyConfig) || {}) || {}
  base.props = base.props || {}
  base.props.__fc = {
    schemaVersion: 'fc-v2',
    engine: 'form-create',
    ruleHash: envelope && envelope.meta ? envelope.meta.ruleHash : '',
    rule: cloneSerializable(envelope ? envelope.rule : []) || [],
    option: cloneSerializable(envelope ? envelope.option : {}) || {}
  }
  return base
}

/**
 * 绑定运行时事件处理函数，返回仅供渲染使用的规则
 *
 * @param {Object} envelope 规则信封
 * @param {Function} getFormData 读取当前表单数据的函数
 * @returns {Array<Object>} 可渲染规则
 */
export function bindRuntimeHandlers(envelope, getFormData) {
  if (!envelope) {
    return []
  }
  const rule = cloneSerializable(envelope.rule || []) || []
  rule.forEach(item => {
    const key = item.__fc && item.__fc.onChangeKey
    if (!key) {
      return
    }
    item.on = item.on || {}
    item.on.change = val => {
      const handler = resolveEvent(key)
      if (typeof handler === 'function') {
        handler(val, typeof getFormData === 'function' ? getFormData() : {})
      }
    }
  })
  return rule
}

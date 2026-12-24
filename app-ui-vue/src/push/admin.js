import {sendNotify} from '@/api/push-message'
import {MESSAGE_TYPES, PRIORITIES, TOPIC_BROADCAST, TOPIC_USER_NAME_PREFIX} from '@/push/push-message'

/**
 * 系统通知发布封装层（可复用基础工具）
 * <p>
 * 面向管理侧的通知发布能力收敛：表单结构化校验、新链路 notify 接口（/private/push/message/notify）
 * 提交、按发布范围（全体广播 topic / 逐用户精确 topic）投递与结果汇总、已发送记录行规范化。
 * 接收人不随表单传递，由后端 TopicPrefixNotifyReceiverResolver 按 topic 前缀查询用户表解析：
 * global.broadcast → 全体激活用户；user.name.{userName} → 按用户名精确匹配。
 * 本模块不依赖任何 Vue 组件与 UI 库，可被任意模块直接调用；
 * 用户可读文案由调用方基于返回的结构化结果自行映射 i18n。
 * </p>
 */

/**
 * 表单字段长度上限
 */
export const NOTIFY_FORM_LIMITS = {
  /**
   * 标题最大长度
   */
  title: 50,
  /**
   * 正文最大长度
   */
  content: 500
}

/**
 * 表单结构化校验（不抛异常，返回结构化结果，文案由调用方映射 i18n）
 * <p>
 * 校验规则：标题/正文必填且不超长；type/priority 须在契约白名单内；
 * 范围 scope 为 all 或 users，users 时用户名列表非空且每项非空字符串。
 * </p>
 *
 * @param {Object} form 通知表单 { title, content, type, priority, url?, scope, users? }
 * @returns {Object} { valid, errors: Array<{field, code}> }，code: required/tooLong/invalid/empty
 */
export function validateNotifyForm(form) {
  const errors = []
  const title = typeof form.title === 'string' ? form.title.trim() : ''
  const content = typeof form.content === 'string' ? form.content.trim() : ''

  if (!title) {
    errors.push({ field: 'title', code: 'required' })
  } else if (title.length > NOTIFY_FORM_LIMITS.title) {
    errors.push({ field: 'title', code: 'tooLong' })
  }

  if (!content) {
    errors.push({ field: 'content', code: 'required' })
  } else if (content.length > NOTIFY_FORM_LIMITS.content) {
    errors.push({ field: 'content', code: 'tooLong' })
  }

  if (!Object.values(MESSAGE_TYPES).includes(form.type)) {
    errors.push({ field: 'type', code: 'invalid' })
  }

  if (!Object.values(PRIORITIES).includes(form.priority)) {
    errors.push({ field: 'priority', code: 'invalid' })
  }

  if (form.scope !== 'all' && form.scope !== 'users') {
    errors.push({ field: 'scope', code: 'invalid' })
  } else if (form.scope === 'users') {
    const users = Array.isArray(form.users) ? form.users : []
    const valid = users.filter(item => typeof item === 'string' && item.trim())
    if (!valid.length) {
      errors.push({ field: 'users', code: 'empty' })
    }
  }

  return { valid: !errors.length, errors }
}

/**
 * 解析后端消息时间为毫秒时间戳
 *
 * @param {*} value 后端返回的时间值（数字时间戳或日期字符串）
 * @returns {number} 毫秒时间戳，解析失败回退当前时间
 */
function parseMessageTime(value) {
  if (typeof value === 'number' && Number.isFinite(value)) {
    return value
  }
  if (typeof value === 'string' && value) {
    let parsed = new Date(value).getTime()
    if (Number.isNaN(parsed)) {
      parsed = new Date(value.replace(/-/g, '/')).getTime()
    }
    if (!Number.isNaN(parsed)) {
      return parsed
    }
  }
  return Date.now()
}

/**
 * 将后端已发送消息行规范化为页面视图对象
 *
 * @param {Object} row 后端 PushSentMessageVO
 * @returns {Object|null} 规范化后的消息行，非法行返回 null
 */
export function normalizeSentMessage(row) {
  if (!row || row.messageId == null) {
    return null
  }
  const receiverCount = Number(row.receiverCount)
  return {
    id: String(row.messageId),
    messageId: String(row.messageId),
    topic: row.topic || '',
    type: row.msgType || '',
    title: row.title || '',
    content: row.content || '',
    priority: Object.values(PRIORITIES).includes(row.priority) ? row.priority : PRIORITIES.NORMAL,
    sender: row.sender || '',
    url: row.url || '',
    timestamp: parseMessageTime(row.createTime),
    receiverCount: Number.isFinite(receiverCount) && receiverCount > 0 ? Math.floor(receiverCount) : 0
  }
}

/**
 * 发布系统通知（新链路 notify 接口）
 * <p>
 * 全体范围走 global.broadcast topic 单次提交；指定用户逐人 user.name.{userName} topic 提交
 * （任一条失败不中断其余投递）。接收人由后端按 topic 前缀查询用户表解析并 fan-out + 发信令，
 * HTTP 请求成功不等于送达——每个目标的真实送达规模以后端返回的 receiverCount 为准：
 * receiverCount=0 表示该目标未解析到任何接收人（如用户名不存在），计入失败目标。
 * 网络异常被捕获并归入该条投递的失败结果，不向上抛出。
 * </p>
 *
 * @param {Object} form 通知表单 { title, content, type, priority, url?, scope, users? }
 * @returns {Promise<Object>} { ok, summary: {total, delivered, failed, receivers},
 *          results: Array<{target, topic, ok, receiverCount, messageId?, error?}>, validation? }
 */
export async function publishNotify(form) {
  const check = validateNotifyForm(form)
  if (!check.valid) {
    return {
      ok: false,
      summary: { total: 0, delivered: 0, failed: 0, receivers: 0 },
      results: [],
      validation: check
    }
  }

  const baseForm = {
    msgType: form.type,
    title: form.title,
    content: form.content,
    priority: form.priority,
    url: form.url || '',
    source: 'http'
  }

  const plan = form.scope === 'all'
    ? [{ target: '*', topic: TOPIC_BROADCAST }]
    : form.users
      .filter(item => typeof item === 'string' && item.trim())
      .map(username => ({ target: username.trim(), topic: TOPIC_USER_NAME_PREFIX + username.trim() }))

  const settled = await Promise.all(plan.map(async item => {
    try {
      const result = await sendNotify(Object.assign({}, baseForm, { topic: item.topic }))
      const receiverCount = result && typeof result.receiverCount === 'number' ? result.receiverCount : 0
      return {
        target: item.target,
        topic: item.topic,
        ok: result != null && receiverCount > 0,
        receiverCount,
        messageId: result ? result.messageId : null
      }
    } catch (e) {
      console.warn('[push-admin] 发布失败', item.target, e)
      return { target: item.target, topic: item.topic, ok: false, receiverCount: 0, error: e && e.message }
    }
  }))

  const delivered = settled.filter(item => item.ok).length
  const failed = settled.length - delivered
  const receivers = settled.reduce((sum, item) => sum + item.receiverCount, 0)
  const summary = { total: settled.length, delivered, failed, receivers }

  return { ok: failed === 0, summary, results: settled }
}

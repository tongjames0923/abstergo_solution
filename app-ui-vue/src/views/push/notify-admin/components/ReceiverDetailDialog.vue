<template>
  <el-dialog
    :visible="visible"
    :title="$t('notifyAdmin.receiver.title')"
    width="680px"
    append-to-body
    class="rd-dialog"
    @close="$emit('update:visible', false)"
  >
    <div class="rd-body">
      <div v-if="loading" class="rd-state">
        <i class="el-icon-loading" />
        <p>{{ $t('notifyAdmin.receiver.loading') }}</p>
      </div>

      <div v-else-if="error" class="rd-state rd-state--error">
        <i class="el-icon-warning-outline" />
        <p>{{ error }}</p>
        <button type="button" class="rd-retry-btn" @click="$emit('retry')">
          {{ $t('notifyAdmin.receiver.retry') }}
        </button>
      </div>

      <template v-else-if="message">
        <div class="rd-summary" :style="{ '--accent': accent }">
          <span class="rd-summary-rail" />
          <div class="rd-summary-body">
            <div class="rd-summary-meta">
              <span class="rd-type"><i class="rd-type-dot" />{{ typeLabel }}</span>
              <span
                class="rd-priority"
                :class="{ 'is-emphasis': priorityVisible }"
                :style="priorityStyle"
              >
                {{ $t('push.priority.' + priority) }}
              </span>
              <span class="rd-sent-time">{{ formatTime(message.createTime || recordTimestamp) }}</span>
            </div>
            <h5 class="rd-title">{{ message.title || $t('notifyAdmin.history.untitled') }}</h5>
            <p class="rd-content">{{ message.content || $t('notifyAdmin.history.noContent') }}</p>
            <div class="rd-origin">
              <span v-if="message.sender">{{ $t('notifyAdmin.history.sender', { name: message.sender }) }}</span>
              <span class="rd-topic">{{ $t('notifyAdmin.receiver.channel', { channel: topicText }) }}</span>
            </div>
          </div>
        </div>

        <div class="rd-stats">
          <div class="rd-stat">
            <span class="rd-stat-label">{{ $t('notifyAdmin.receiver.total') }}</span>
            <strong class="rd-stat-value">{{ receivers.length }}</strong>
          </div>
          <div class="rd-stat rd-stat--read">
            <span class="rd-stat-label">{{ $t('notifyAdmin.receiver.read') }}</span>
            <strong class="rd-stat-value">{{ readCount }}</strong>
          </div>
          <div class="rd-stat rd-stat--unread">
            <span class="rd-stat-label">{{ $t('notifyAdmin.receiver.unread') }}</span>
            <strong class="rd-stat-value">{{ unreadCount }}</strong>
          </div>
          <div class="rd-stat rd-stat--rate">
            <span class="rd-stat-label">{{ $t('notifyAdmin.receiver.readRate') }}</span>
            <strong class="rd-stat-value">{{ readRate }}</strong>
          </div>
        </div>

        <div class="rd-progress" :aria-label="$t('notifyAdmin.receiver.readRate')">
          <span class="rd-progress-fill" :style="{ width: readPercent + '%' }" />
        </div>

        <div class="rd-receivers">
          <div class="rd-receivers-head">
            <span class="rd-receivers-title">{{ $t('notifyAdmin.receiver.listTitle') }}</span>
            <span class="rd-receivers-hint">{{ $t('notifyAdmin.receiver.listHint') }}</span>
          </div>

          <div v-if="!receivers.length" class="rd-empty">
            <i class="el-icon-user" />
            <p>{{ $t('notifyAdmin.receiver.empty') }}</p>
          </div>

          <ul v-else class="rd-receiver-list">
            <li v-for="item in receivers" :key="item.userId" class="rd-receiver">
              <span class="rd-avatar">{{ initialOf(item) }}</span>
              <span class="rd-receiver-info">
                <span class="rd-receiver-name">{{ displayName(item) }}</span>
                <span v-if="accountText(item)" class="rd-receiver-account">{{ accountText(item) }}</span>
              </span>
              <span class="rd-read-badge" :class="{ 'is-read': item.readFlag }">
                <i class="rd-read-dot" />{{ item.readFlag ? $t('notifyAdmin.receiver.read') : $t('notifyAdmin.receiver.unread') }}
              </span>
              <span class="rd-read-time">{{ item.readFlag ? formatTime(item.readTime) : '—' }}</span>
            </li>
          </ul>
        </div>
      </template>

      <div v-else class="rd-state">
        <i class="el-icon-document" />
        <p>{{ $t('notifyAdmin.receiver.empty') }}</p>
      </div>
    </div>

    <div slot="footer" class="rd-footer">
      <el-button size="small" @click="$emit('update:visible', false)">
        {{ $t('notifyAdmin.receiver.close') }}
      </el-button>
      <el-button
        size="small"
        type="primary"
        icon="el-icon-refresh-right"
        :disabled="!record"
        @click="$emit('resend', record)"
      >
        {{ $t('notifyAdmin.history.resend') }}
      </el-button>
    </div>
  </el-dialog>
</template>

<script>
import {priorityBadge, resolveTypeKey, typeAccent} from '@/push/message-display'
import {TOPIC_BROADCAST} from '@/push/push-message'

/**
 * 接收人明细弹窗
 * <p>
 * 展示单条消息的投递事实：接收人用户名/昵称、逐人已读状态与首次已读时间；
 * 数据来自 /private/push/message/chain（PushMessageChainVO.receiverDetails），
 * 旧后端缺少 receiverDetails 时回退用 receivers + READ 操作日志推导。
 * </p>
 */
export default {
  name: 'ReceiverDetailDialog',
  props: {
    /**
     * 弹窗显隐（配合 .sync）
     */
    visible: {
      type: Boolean,
      default: false
    },
    /**
     * 全链路加载中
     */
    loading: {
      type: Boolean,
      default: false
    },
    /**
     * 加载失败文案
     */
    error: {
      type: String,
      default: ''
    },
    /**
     * 全链路视图（PushMessageChainVO）
     */
    chain: {
      type: Object,
      default: null
    },
    /**
     * 当前查看的列表行
     */
    record: {
      type: Object,
      default: null
    }
  },
  computed: {
    message() {
      return this.chain && this.chain.message ? this.chain.message : null
    },
    recordTimestamp() {
      return this.record ? this.record.timestamp : null
    },
    accent() {
      return typeAccent(this.message ? this.message.msgType : '')
    },
    typeLabel() {
      return this.$t('push.type.' + resolveTypeKey(this.message ? this.message.msgType : ''))
    },
    priority() {
      return this.message && this.message.priority ? this.message.priority : 'normal'
    },
    priorityVisible() {
      return priorityBadge(this.priority).visible
    },
    priorityStyle() {
      const badge = priorityBadge(this.priority)
      if (!badge.visible) {
        return {}
      }
      return {
        color: badge.accent,
        background: badge.accent + '1f',
        borderColor: badge.accent + '3d'
      }
    },
    topicText() {
      const topic = this.message && this.message.topic
      if (!topic || topic === TOPIC_BROADCAST) {
        return this.$t('notifyAdmin.history.scopeAll')
      }
      return topic
    },
    receivers() {
      if (!this.chain) {
        return []
      }
      const details = Array.isArray(this.chain.receiverDetails) ? this.chain.receiverDetails : []
      if (details.length) {
        return details.map(item => ({
          userId: item.userId != null ? String(item.userId) : '',
          userName: item.userName || '',
          nickName: item.nickName || '',
          readFlag: Boolean(item.readFlag),
          readTime: item.readTime || null
        }))
      }
      const readTimes = {}
      const operations = Array.isArray(this.chain.operations) ? this.chain.operations : []
      operations.forEach(op => {
        if (op && op.opType === 'READ' && op.operator != null && op.opTime) {
          const key = String(op.operator)
          const current = readTimes[key]
          const opTime = this.parseTime(op.opTime)
          if (current == null || (opTime != null && opTime < current)) {
            readTimes[key] = opTime
          }
        }
      })
      const ids = Array.isArray(this.chain.receivers) ? this.chain.receivers : []
      return ids.map(id => {
        const key = String(id)
        const readTime = readTimes[key]
        return {
          userId: key,
          userName: '',
          nickName: '',
          readFlag: readTime != null,
          readTime
        }
      })
    },
    readCount() {
      return this.receivers.filter(item => item.readFlag).length
    },
    unreadCount() {
      return this.receivers.length - this.readCount
    },
    readPercent() {
      if (!this.receivers.length) {
        return 0
      }
      return Math.round((this.readCount / this.receivers.length) * 100)
    },
    readRate() {
      return this.readPercent + '%'
    }
  },
  methods: {
    parseTime(value) {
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
      return null
    },
    formatTime(value) {
      const ts = this.parseTime(value)
      if (ts == null) {
        return '—'
      }
      const date = new Date(ts)
      const pad = num => String(num).padStart(2, '0')
      return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate()) +
        ' ' + pad(date.getHours()) + ':' + pad(date.getMinutes())
    },
    displayName(item) {
      if (item.nickName) {
        return item.nickName
      }
      if (item.userName) {
        return item.userName
      }
      return this.$t('notifyAdmin.receiver.unknownUser', { id: item.userId })
    },
    accountText(item) {
      if (item.nickName && item.userName) {
        return item.userName
      }
      if (item.userName && item.userId) {
        return '#' + item.userId
      }
      return ''
    },
    initialOf(item) {
      const name = this.displayName(item)
      return name ? name.slice(0, 1).toUpperCase() : '?'
    }
  }
}
</script>

<style lang="scss" scoped>
@import '~@/styles/variables.scss';
@import '~@/styles/mixin.scss';

$ink: #1d1d1f;
$ink-soft: #3a3a3c;
$muted: #6e6e73;
$faint: #a1a1a6;
$line: rgba(0, 0, 0, 0.07);
$blue: #0a84ff;
$green: #34c759;
$red: #ff3b30;

.rd-body {
  min-width: 0;
}

.rd-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 46px 16px;
  text-align: center;
  color: $faint;

  i {
    font-size: 26px;
    margin-bottom: 10px;
  }

  p {
    margin: 0;
    max-width: 420px;
    font-size: 12.5px;
    line-height: 1.6;
  }
}

.rd-state--error {
  color: $red;
}

.rd-retry-btn {
  appearance: none;
  margin-top: 14px;
  padding: 6px 16px;
  border-radius: 999px;
  border: 1px solid rgba(10, 132, 255, 0.25);
  background: rgba(10, 132, 255, 0.08);
  color: $blue;
  font-family: inherit;
  font-size: 12px;
  cursor: pointer;

  &:hover {
    background: $blue;
    border-color: $blue;
    color: #fff;
  }
}

.rd-summary {
  position: relative;
  padding: 15px 16px 15px 20px;
  border-radius: 14px;
  border: 1px solid rgba(0, 0, 0, 0.06);
  background: rgba(255, 255, 255, 0.72);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.85);
  overflow: hidden;
}

.rd-summary-rail {
  position: absolute;
  left: 0;
  top: 12px;
  bottom: 12px;
  width: 4px;
  border-radius: 0 4px 4px 0;
  background: var(--accent);
}

.rd-summary-body {
  min-width: 0;
}

.rd-summary-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 7px;
  font-size: 11px;
}

.rd-type {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: $ink-soft;
  padding: 1px 8px;
  border-radius: 999px;
  background: rgba(0, 0, 0, 0.04);
}

.rd-type-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--accent);
}

.rd-priority {
  padding: 1px 8px;
  border-radius: 999px;
  border: 1px solid transparent;
  color: $muted;
  background: rgba(0, 0, 0, 0.025);

  &.is-emphasis {
    font-weight: 600;
  }
}

.rd-sent-time {
  margin-left: auto;
  font-family: 'DIN Alternate', 'Avenir Next', 'Helvetica Neue', sans-serif;
  font-variant-numeric: tabular-nums;
  color: $faint;
}

.rd-title {
  margin: 0;
  font-size: 14.5px;
  font-weight: 700;
  color: $ink;
  line-height: 1.45;
  word-break: break-word;
}

.rd-content {
  margin: 5px 0 0;
  font-size: 12.5px;
  line-height: 1.65;
  color: $muted;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 120px;
  overflow-y: auto;
}

.rd-origin {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 9px;
  font-size: 10.5px;
  color: $faint;
}

.rd-topic {
  font-family: 'SF Mono', Menlo, monospace;
  word-break: break-all;
}

.rd-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
  margin-top: 14px;
}

.rd-stat {
  padding: 10px 12px;
  border-radius: 11px;
  border: 1px solid $line;
  background: rgba(255, 255, 255, 0.52);

  &--read .rd-stat-value {
    color: #1d7a3d;
  }

  &--unread .rd-stat-value {
    color: #9a6200;
  }
}

.rd-stat-label {
  display: block;
  font-size: 10.5px;
  color: $faint;
  margin-bottom: 3px;
}

.rd-stat-value {
  font-family: 'DIN Alternate', 'Avenir Next', 'Helvetica Neue', sans-serif;
  font-size: 18px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  color: $ink;
}

.rd-progress {
  height: 4px;
  margin-top: 10px;
  border-radius: 999px;
  background: rgba(0, 0, 0, 0.06);
  overflow: hidden;
}

.rd-progress-fill {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, $green, #6ddb88);
  transition: width 0.35s ease;
}

.rd-receivers {
  margin-top: 16px;
}

.rd-receivers-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 8px;
}

.rd-receivers-title {
  font-size: 12.5px;
  font-weight: 600;
  color: $ink-soft;
}

.rd-receivers-hint {
  font-size: 10.5px;
  color: $faint;
}

.rd-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 24px 12px;
  border-radius: 12px;
  border: 1px dashed rgba(0, 0, 0, 0.1);
  color: $faint;
  font-size: 12px;

  i {
    font-size: 22px;
  }

  p {
    margin: 0;
  }
}

.rd-receiver-list {
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: 300px;
  overflow-y: auto;
  border-radius: 12px;
  border: 1px solid $line;
  background: rgba(255, 255, 255, 0.5);
}

.rd-receiver {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  font-size: 12px;

  & + .rd-receiver {
    border-top: 1px solid rgba(0, 0, 0, 0.05);
  }
}

.rd-avatar {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  font-size: 11.5px;
  font-weight: 600;
  color: $blue;
  background: rgba(10, 132, 255, 0.1);
  border: 1px solid rgba(10, 132, 255, 0.16);
}

.rd-receiver-info {
  display: flex;
  flex-direction: column;
  min-width: 0;
  flex: 1;
  gap: 1px;
}

.rd-receiver-name {
  color: $ink;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rd-receiver-account {
  font-size: 10.5px;
  color: $faint;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rd-read-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 10.5px;
  white-space: nowrap;
  color: #9a6200;
  background: rgba(255, 159, 10, 0.1);
  border: 1px solid rgba(255, 159, 10, 0.22);

  &.is-read {
    color: #1d7a3d;
    background: rgba(52, 199, 89, 0.1);
    border-color: rgba(52, 199, 89, 0.22);
  }
}

.rd-read-dot {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: currentColor;
}

.rd-read-time {
  flex-shrink: 0;
  width: 118px;
  text-align: right;
  font-family: 'DIN Alternate', 'Avenir Next', 'Helvetica Neue', sans-serif;
  font-variant-numeric: tabular-nums;
  font-size: 10.5px;
  color: $faint;
}

.rd-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

@include respond-to(phone) {
  .rd-stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .rd-receiver {
    flex-wrap: wrap;
    gap: 6px 8px;
  }

  .rd-read-time {
    width: auto;
    margin-left: auto;
  }

  .rd-receiver-list {
    max-height: 42vh;
  }

  .rd-sent-time {
    margin-left: 0;
  }
}
</style>

<template>
  <div class="ph-panel">
    <div class="ph-head">
      <div class="ph-head-main">
        <div class="ph-title-row">
          <h4 class="ph-title">{{ $t('notifyAdmin.history.title') }}</h4>
          <span class="ph-persist-badge">
            <i class="el-icon-connection" />
            {{ $t('notifyAdmin.history.persistedBadge') }}
          </span>
        </div>
        <p class="ph-sub">{{ $t('notifyAdmin.history.persistedTip') }}</p>
      </div>
      <div class="ph-head-side">
        <span class="ph-count">{{ $t('notifyAdmin.history.count', { n: total }) }}</span>
        <button
          type="button"
          class="ph-icon-btn"
          :class="{ 'is-spinning': loading }"
          :disabled="loading"
          :title="$t('notifyAdmin.history.refresh')"
          @click="$emit('refresh')"
        >
          <i class="el-icon-refresh" />
        </button>
      </div>
    </div>

    <div class="ph-toolbar">
      <el-input
        v-model="keywordInput"
        class="ph-search"
        size="small"
        clearable
        prefix-icon="el-icon-search"
        :placeholder="$t('notifyAdmin.history.searchPlaceholder')"
        @keyup.enter.native="emitSearch"
        @clear="handleClear"
      />
      <div class="ph-type-filter">
        <button
          v-for="tab in typeTabs"
          :key="tab.value"
          type="button"
          class="ph-type-tab"
          :class="{ 'is-active': msgType === tab.value }"
          :style="{ '--tab-accent': tab.accent }"
          @click="selectType(tab.value)"
        >
          <i v-if="tab.value" class="ph-type-dot" />
          {{ tab.label }}
        </button>
      </div>
    </div>

    <div v-if="error && !records.length" class="ph-state ph-state--error">
      <i class="el-icon-warning-outline" />
      <p class="ph-state-title">{{ $t('notifyAdmin.history.loadFailed') }}</p>
      <p class="ph-state-hint">{{ error }}</p>
      <button type="button" class="ph-retry-btn" @click="$emit('refresh')">
        {{ $t('notifyAdmin.history.retry') }}
      </button>
    </div>

    <div v-else-if="loading && !records.length" class="ph-skeleton">
      <div v-for="n in 4" :key="n" class="ph-skeleton-row">
        <span class="ph-skeleton-block ph-skeleton-block--rail" />
        <span class="ph-skeleton-block ph-skeleton-block--time" />
        <span class="ph-skeleton-block ph-skeleton-block--title" />
        <span class="ph-skeleton-block ph-skeleton-block--meta" />
      </div>
    </div>

    <div v-else-if="!records.length" class="ph-state ph-empty">
      <span class="ph-empty-ring"><i class="el-icon-s-promotion" /></span>
      <p class="ph-state-title">{{ $t('notifyAdmin.history.empty') }}</p>
      <p class="ph-state-hint">{{ hasFilter ? $t('notifyAdmin.history.emptyFiltered') : $t('notifyAdmin.history.emptyHint') }}</p>
      <button v-if="hasFilter" type="button" class="ph-retry-btn" @click="clearFilters">
        {{ $t('notifyAdmin.history.clearFilter') }}
      </button>
    </div>

    <template v-else>
      <div class="ph-list" :class="{ 'is-loading': loading }">
        <article
          v-for="item in records"
          :key="item.id"
          class="ph-row"
          :style="{ '--row-accent': accentOf(item.type) }"
        >
          <span class="ph-row-rail" />
          <div class="ph-time-col">
            <span class="ph-time-date">{{ formatDate(item.timestamp) }}</span>
            <span class="ph-time-hour">{{ formatHour(item.timestamp) }}</span>
          </div>
          <div class="ph-main">
            <h5 class="ph-row-title" :title="item.title">{{ item.title || $t('notifyAdmin.history.untitled') }}</h5>
            <p class="ph-row-content" :title="item.content">{{ item.content || $t('notifyAdmin.history.noContent') }}</p>
            <div class="ph-row-meta">
              <span class="ph-meta-chip ph-meta-chip--type">
                <i class="ph-meta-dot" />{{ typeLabel(item.type) }}
              </span>
              <span
                class="ph-meta-chip ph-meta-chip--priority"
                :class="{ 'is-emphasis': isHighPriority(item.priority) }"
                :style="priorityStyle(item.priority)"
              >
                {{ $t('push.priority.' + item.priority) }}
              </span>
              <span class="ph-meta-text">{{ scopeText(item) }}</span>
              <span v-if="item.sender" class="ph-meta-text ph-meta-sender">
                {{ $t('notifyAdmin.history.sender', { name: item.sender }) }}
              </span>
            </div>
          </div>
          <div class="ph-audience" :class="{ 'is-zero': !item.receiverCount }">
            <i class="el-icon-user" />
            <span>{{ $t('notifyAdmin.history.receiverCount', { n: item.receiverCount }) }}</span>
          </div>
          <div class="ph-actions">
            <button type="button" class="ph-action" @click="$emit('receivers', item)">
              <i class="el-icon-view" />{{ $t('notifyAdmin.history.viewReceivers') }}
            </button>
            <button type="button" class="ph-action ph-action--primary" @click="$emit('resend', item)">
              <i class="el-icon-refresh-right" />{{ $t('notifyAdmin.history.resend') }}
            </button>
          </div>
        </article>
      </div>

      <div v-if="total > pageSize" class="ph-pagination">
        <el-pagination
          background
          layout="prev, pager, next"
          :pager-count="5"
          :current-page="pageNum"
          :page-size="pageSize"
          :total="total"
          @current-change="$emit('page-change', $event)"
        />
      </div>
    </template>
  </div>
</template>

<script>
import {MESSAGE_TYPES, TOPIC_BROADCAST, TOPIC_USER_NAME_PREFIX} from '@/push/push-message'
import {priorityBadge, resolveTypeKey, typeAccent} from '@/push/message-display'

/**
 * 已发送消息列表面板
 * <p>
 * 展示后端持久化的发送记录（服务端分页，非本地缓存）：支持标题搜索、类型筛选、刷新与分页，
 * 每行可查看接收人明细（含逐人已读状态）或发起指定重发。
 * 数据与请求由父组件持有，本组件只负责展示与事件上抛。
 * </p>
 */
export default {
  name: 'PublishHistoryPanel',
  props: {
    /**
     * 已发送消息列表（normalizeSentMessage 规范化后）
     */
    records: {
      type: Array,
      default: () => []
    },
    /**
     * 服务端返回的总条数
     */
    total: {
      type: Number,
      default: 0
    },
    /**
     * 列表加载中
     */
    loading: {
      type: Boolean,
      default: false
    },
    /**
     * 列表加载失败文案
     */
    error: {
      type: String,
      default: ''
    },
    /**
     * 当前页码
     */
    pageNum: {
      type: Number,
      default: 1
    },
    /**
     * 每页条数
     */
    pageSize: {
      type: Number,
      default: 10
    },
    /**
     * 标题关键字
     */
    keyword: {
      type: String,
      default: ''
    },
    /**
     * 消息类型筛选（空串为全部）
     */
    msgType: {
      type: String,
      default: ''
    }
  },
  data() {
    return {
      keywordInput: this.keyword
    }
  },
  computed: {
    typeTabs() {
      const tabs = [
        { value: '', label: this.$t('notifyAdmin.history.typeAll'), accent: '#8e8e93' }
      ]
      Object.values(MESSAGE_TYPES).forEach(value => {
        tabs.push({
          value,
          label: this.$t('push.type.' + value),
          accent: typeAccent(value)
        })
      })
      return tabs
    },
    hasFilter() {
      return Boolean(this.keywordInput || this.msgType)
    }
  },
  watch: {
    keyword(val) {
      this.keywordInput = val
    }
  },
  methods: {
    emitSearch() {
      this.$emit('search', { keyword: this.keywordInput.trim(), msgType: this.msgType })
    },
    handleClear() {
      this.keywordInput = ''
      this.emitSearch()
    },
    selectType(value) {
      this.$emit('search', { keyword: this.keywordInput.trim(), msgType: value })
    },
    clearFilters() {
      this.keywordInput = ''
      this.$emit('search', { keyword: '', msgType: '' })
    },
    accentOf(type) {
      return typeAccent(type)
    },
    typeLabel(type) {
      return this.$t('push.type.' + resolveTypeKey(type))
    },
    isHighPriority(priority) {
      return priorityBadge(priority).visible
    },
    priorityStyle(priority) {
      const badge = priorityBadge(priority)
      if (!badge.visible) {
        return {}
      }
      return {
        color: badge.accent,
        background: badge.accent + '1f',
        borderColor: badge.accent + '3d'
      }
    },
    scopeText(item) {
      if (!item.topic || item.topic === TOPIC_BROADCAST) {
        return this.$t('notifyAdmin.history.scopeAll')
      }
      if (item.topic.indexOf(TOPIC_USER_NAME_PREFIX) === 0) {
        return this.$t('notifyAdmin.history.scopeUser', {
          user: item.topic.slice(TOPIC_USER_NAME_PREFIX.length)
        })
      }
      return item.topic
    },
    formatDate(ts) {
      const date = new Date(ts)
      const pad = value => String(value).padStart(2, '0')
      return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate())
    },
    formatHour(ts) {
      const date = new Date(ts)
      const pad = value => String(value).padStart(2, '0')
      return pad(date.getHours()) + ':' + pad(date.getMinutes())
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

.ph-panel {
  @include responsive-container;
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.ph-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
  margin-bottom: 16px;
}

.ph-head-main {
  min-width: 0;
}

.ph-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 9px;
}

.ph-title {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 0.01em;
  color: $ink;
}

.ph-persist-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 10.5px;
  letter-spacing: 0.04em;
  color: #1d7a3d;
  background: rgba(52, 199, 89, 0.1);
  border: 1px solid rgba(52, 199, 89, 0.22);
}

.ph-sub {
  margin: 6px 0 0;
  font-size: 11.5px;
  line-height: 1.55;
  color: $faint;
}

.ph-head-side {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.ph-count {
  font-family: 'DIN Alternate', 'Avenir Next', 'Helvetica Neue', sans-serif;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  padding: 3px 10px;
  border-radius: 999px;
  color: $blue;
  background: rgba(10, 132, 255, 0.07);
  border: 1px solid rgba(10, 132, 255, 0.16);
  white-space: nowrap;
}

.ph-icon-btn {
  appearance: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  border: 1px solid $line;
  background: rgba(255, 255, 255, 0.7);
  color: $muted;
  cursor: pointer;
  transition: all 0.18s ease;

  &:hover:not(:disabled) {
    color: $blue;
    border-color: rgba(10, 132, 255, 0.28);
    background: rgba(255, 255, 255, 0.95);
  }

  &.is-spinning i {
    animation: ph-spin 0.9s linear infinite;
  }

  &:disabled {
    opacity: 0.55;
    cursor: default;
  }
}

@keyframes ph-spin {
  to {
    transform: rotate(360deg);
  }
}

/* ---------- 筛选工具条 ---------- */
.ph-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
}

.ph-search {
  width: 240px;
  max-width: 100%;
}

.ph-type-filter {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.ph-type-tab {
  appearance: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 11px;
  border-radius: 999px;
  border: 1px solid $line;
  background: rgba(255, 255, 255, 0.62);
  font-family: inherit;
  font-size: 11.5px;
  color: $muted;
  cursor: pointer;
  transition: all 0.16s ease;

  &:hover {
    color: $ink-soft;
    border-color: rgba(0, 0, 0, 0.14);
    background: rgba(255, 255, 255, 0.9);
  }

  &.is-active {
    color: $ink;
    font-weight: 600;
    border-color: var(--tab-accent);
    background: rgba(255, 255, 255, 0.96);
    box-shadow: 0 2px 9px rgba(12, 18, 38, 0.08);
  }
}

.ph-type-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--tab-accent);
}

/* ---------- 状态 ---------- */
.ph-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 42px 16px;
  text-align: center;
  border-radius: 14px;
  border: 1px dashed rgba(0, 0, 0, 0.1);
  background: rgba(255, 255, 255, 0.38);
}

.ph-state > i {
  font-size: 28px;
  margin-bottom: 10px;
  color: $faint;
}

.ph-state--error > i {
  color: $red;
}

.ph-state-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: $ink-soft;
}

.ph-state-hint {
  margin: 5px 0 0;
  max-width: 420px;
  font-size: 11.5px;
  line-height: 1.6;
  color: $faint;
}

.ph-retry-btn {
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
  transition: all 0.16s ease;

  &:hover {
    background: $blue;
    border-color: $blue;
    color: #fff;
  }
}

.ph-empty-ring {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 52px;
  height: 52px;
  margin-bottom: 12px;
  border-radius: 50%;
  border: 1px dashed rgba(0, 0, 0, 0.14);
  color: $faint;
  font-size: 20px;
}

/* ---------- 骨架屏 ---------- */
.ph-skeleton {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ph-skeleton-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.42);
}

.ph-skeleton-block {
  display: block;
  height: 12px;
  border-radius: 6px;
  background: linear-gradient(90deg, rgba(0, 0, 0, 0.05), rgba(0, 0, 0, 0.09), rgba(0, 0, 0, 0.05));
  background-size: 200% 100%;
  animation: ph-shimmer 1.3s linear infinite;

  &--rail {
    width: 3px;
    height: 34px;
  }

  &--time {
    width: 78px;
    flex-shrink: 0;
  }

  &--title {
    flex: 1;
    max-width: 320px;
  }

  &--meta {
    width: 110px;
    margin-left: auto;
  }
}

@keyframes ph-shimmer {
  from {
    background-position: 200% 0;
  }
  to {
    background-position: -200% 0;
  }
}

/* ---------- 列表 ---------- */
.ph-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  transition: opacity 0.18s ease;

  &.is-loading {
    opacity: 0.55;
    pointer-events: none;
  }
}

.ph-row {
  position: relative;
  display: grid;
  grid-template-columns: 106px minmax(0, 1fr) auto auto;
  align-items: center;
  gap: 16px;
  padding: 14px 16px 14px 18px;
  border-radius: 13px;
  border: 1px solid rgba(0, 0, 0, 0.055);
  background: rgba(255, 255, 255, 0.56);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.75);
  transition: background 0.18s ease, box-shadow 0.18s ease, transform 0.18s ease;

  &:hover {
    background: rgba(255, 255, 255, 0.88);
    box-shadow:
      0 8px 22px rgba(12, 18, 38, 0.07),
      inset 0 1px 0 rgba(255, 255, 255, 0.9);
  }
}

.ph-row-rail {
  position: absolute;
  left: 0;
  top: 12px;
  bottom: 12px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--row-accent);
}

.ph-time-col {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-family: 'DIN Alternate', 'Avenir Next', 'Helvetica Neue', sans-serif;
  font-variant-numeric: tabular-nums;
}

.ph-time-date {
  font-size: 12px;
  color: $muted;
}

.ph-time-hour {
  font-size: 17px;
  font-weight: 600;
  letter-spacing: 0.02em;
  color: $ink;
}

.ph-main {
  min-width: 0;
}

.ph-row-title {
  margin: 0;
  font-size: 13.5px;
  font-weight: 600;
  color: $ink;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ph-row-content {
  margin: 4px 0 7px;
  font-size: 12px;
  line-height: 1.5;
  color: $muted;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ph-row-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 11px;
  color: $faint;
}

.ph-meta-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 1px 8px;
  border-radius: 999px;
  border: 1px solid transparent;
  font-size: 10.5px;
  line-height: 1.6;
  white-space: nowrap;
}

.ph-meta-chip--type {
  color: $ink-soft;
  background: rgba(0, 0, 0, 0.035);
  border-color: rgba(0, 0, 0, 0.05);
}

.ph-meta-chip--priority {
  color: $muted;
  background: rgba(0, 0, 0, 0.025);
  border-color: rgba(0, 0, 0, 0.04);

  &.is-emphasis {
    font-weight: 600;
  }
}

.ph-meta-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--row-accent);
}

.ph-meta-text {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 200px;
}

.ph-meta-sender {
  max-width: 160px;
}

.ph-audience {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 11px;
  border-radius: 999px;
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  color: #1d7a3d;
  background: rgba(52, 199, 89, 0.1);
  border: 1px solid rgba(52, 199, 89, 0.2);

  &.is-zero {
    color: #9a6200;
    background: rgba(255, 159, 10, 0.1);
    border-color: rgba(255, 159, 10, 0.24);
  }
}

.ph-actions {
  display: flex;
  align-items: center;
  gap: 7px;
}

.ph-action {
  appearance: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 10px;
  border-radius: 8px;
  border: 1px solid rgba(0, 0, 0, 0.09);
  background: rgba(255, 255, 255, 0.72);
  font-family: inherit;
  font-size: 11.5px;
  color: $ink-soft;
  white-space: nowrap;
  cursor: pointer;
  transition: all 0.16s ease;

  &:hover {
    border-color: rgba(10, 132, 255, 0.26);
    color: $blue;
    background: #fff;
  }
}

.ph-action--primary {
  border-color: rgba(10, 132, 255, 0.22);
  color: $blue;
  background: rgba(10, 132, 255, 0.08);

  &:hover {
    color: #fff;
    background: $blue;
    border-color: $blue;
    box-shadow: 0 4px 12px rgba(10, 132, 255, 0.28);
  }
}

.ph-pagination {
  display: flex;
  justify-content: center;
  margin-top: 16px;
}

/* ---------- 窄容器（平板/手机/分栏）降级为卡片行 ---------- */
@include container-down(820px) {
  .ph-row {
    grid-template-columns: 88px minmax(0, 1fr);
    gap: 10px 12px;
  }

  .ph-audience {
    grid-column: 2;
    justify-self: start;
  }

  .ph-actions {
    grid-column: 1 / -1;
    justify-content: flex-end;
    padding-top: 2px;
  }
}

@include container-down(520px) {
  .ph-head {
    flex-direction: column;
    gap: 10px;
  }

  .ph-head-side {
    align-self: flex-start;
  }

  .ph-search {
    width: 100%;
  }

  .ph-row {
    grid-template-columns: minmax(0, 1fr);
    padding: 12px 12px 12px 16px;
  }

  .ph-time-col {
    flex-direction: row;
    align-items: baseline;
    gap: 8px;
  }

  .ph-time-hour {
    font-size: 13px;
  }

  .ph-audience {
    grid-column: 1;
  }

  .ph-actions {
    grid-column: 1;
    justify-content: stretch;

    .ph-action {
      flex: 1;
      justify-content: center;
      padding: 9px 8px;
    }
  }

  .ph-row-title,
  .ph-row-content,
  .ph-meta-text {
    white-space: normal;
    overflow: visible;
  }

  .ph-meta-text {
    max-width: 100%;
  }
}
</style>

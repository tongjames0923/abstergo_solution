<template>
  <el-card class="fc-form-card" shadow="never">
    <div
      v-if="showHeader"
      slot="header"
      class="clearfix card-header"
      :class="{ 'is-clickable': expandable }"
      @click="expandable && toggleExpand()"
    >
      <slot name="header">
        <div class="header-left">
          <span class="card-title">{{ finalTitle }}</span>
          <span v-if="!isExpanded && filledCount > 0" class="filled-summary">
            {{ $t('common.filledConditions', { count: filledCount }) }}
          </span>
        </div>
      </slot>
      <button
        v-if="expandable"
        class="expand-button"
        :class="{ 'is-expanded': isExpanded }"
        type="button"
        :aria-expanded="String(isExpanded)"
        :title="isExpanded ? $t('common.collapse') : $t('common.expand')"
        @click.stop="toggleExpand"
      >
        <i class="el-icon-arrow-down" />
      </button>
    </div>

    <div v-show="isExpanded" class="fc-form-body">
      <slot name="before-form" />

      <form-create
        v-if="runtimeRule.length > 0"
        ref="fcForm"
        v-model="fApi"
        :rule="runtimeRule"
        :option="finalOption"
        :value.sync="formData"
      />

      <div v-else class="fc-form-empty">
        {{ $t('formEngine.empty') }}
      </div>

      <slot name="after-form" />

      <div v-if="$scopedSlots.actions" class="fc-form-actions">
        <slot
          name="actions"
          :form="form"
          :formData="formData"
          :reset="resetForm"
          :submit="submitForm"
        />
      </div>
    </div>
  </el-card>
</template>

<script>
import ResponsiveMixin from '@/mixins/responsive'
import {bindRuntimeHandlers, toFcRule} from './ruleConverter'
import {normalizeRuleTypes} from './customComponents'

/**
 * 按旧配置初始化表单数据
 *
 * @param {Object} value 外部传入值
 * @param {Object} config 表单配置
 * @returns {Object} 初始化后的表单数据
 */
function buildInitialData(value, config) {
  const data = Object.assign({}, value || {})
  const fields = config && Array.isArray(config.fields) ? config.fields : []
  fields.forEach(field => {
    if (!field || !field.prop || data[field.prop] !== undefined) {
      return
    }
    data[field.prop] = field.type === 'date-range' ? [] : undefined
  })
  return data
}

export default {
  name: 'FcFormRenderer',
  mixins: [ResponsiveMixin],
  props: {
    title: {
      type: String,
      default: ''
    },
    config: {
      type: Object,
      default: () => ({})
    },
    value: {
      type: Object,
      default: () => ({})
    },
    formProps: {
      type: Object,
      default: () => ({})
    },
    customComponents: {
      type: Object,
      default: () => ({})
    }
  },
  data() {
    return {
      fApi: {},
      formData: buildInitialData(this.value, this.config),
      envelope: null,
      error: null,
      applyingExternalValue: false,
      isExpanded: !this.config || this.config.expanded !== false
    }
  },
  computed: {
    form() {
      return {
        validate: this.validate,
        resetForm: this.resetForm,
        getFormData: this.getFormData
      }
    },
    finalTitle() {
      if (this.title) {
        return this.title
      }
      if (this.config && this.config.title) {
        return this.config.title
      }
      if (this.config && this.config.props && this.config.props.title) {
        return this.config.props.title
      }
      return ''
    },
    expandable() {
      return !this.config || this.config.expandable !== false
    },
    showHeader() {
      return !this.formProps || this.formProps.showHeader !== false
    },
    filledCount() {
      const values = this.formData || {}
      return Object.keys(values).filter(key => {
        const value = values[key]
        return value !== undefined && value !== null && value !== ''
      }).length
    },
    runtimeRule() {
      if (!this.envelope) {
        return []
      }
      const rule = bindRuntimeHandlers(this.envelope, () => this.formData)
      normalizeRuleTypes(rule)
      return rule
    },
    finalOption() {
      const base = this.envelope ? this.envelope.option : {}
      const option = Object.assign({}, base)
      const formProps = Object.assign({}, this.formProps)
      delete formProps.showHeader
      option.form = Object.assign({}, base.form || {}, formProps, {
        labelPosition: this.isPhone ? 'top' : 'right'
      })
      option.onSubmit = data => this.$emit('submit', data)
      return option
    }
  },
  watch: {
    config: {
      handler(value) {
        this.buildEnvelope()
        this.formData = buildInitialData(this.formData, value)
        this.isExpanded = !value || value.expanded !== false
      },
      immediate: true,
      deep: true
    },
    value: {
      handler(value) {
        this.applyingExternalValue = true
        this.formData = buildInitialData(value, this.config)
        this.$nextTick(() => {
          this.applyingExternalValue = false
        })
      },
      deep: true
    },
    formData: {
      handler(value) {
        if (!this.applyingExternalValue) {
          this.$emit('input', value)
        }
      },
      deep: true
    }
  },
  methods: {
    buildEnvelope() {
      try {
        this.envelope = toFcRule(this.config, { id: this.config && this.config.id })
        this.error = null
      } catch (error) {
        this.envelope = null
        this.error = error
        this.$emit('engine-error', error)
      }
    },
    toggleExpand() {
      this.isExpanded = !this.isExpanded
      this.$emit('expand-change', this.isExpanded)
    },
    validate(callback) {
      if (this.fApi && typeof this.fApi.validate === 'function') {
        return this.fApi.validate(callback)
      }
      if (typeof callback === 'function') {
        callback(false)
      }
    },
    validateField(props, callback) {
      if (this.fApi && typeof this.fApi.validateField === 'function') {
        return this.fApi.validateField(props, callback)
      }
    },
    clearValidate(props) {
      if (this.fApi && typeof this.fApi.clearValidate === 'function') {
        this.fApi.clearValidate(props)
      }
    },
    resetForm() {
      this.formData = buildInitialData({}, this.config)
      if (this.fApi && typeof this.fApi.resetFields === 'function') {
        this.fApi.resetFields()
      }
      this.$emit('reset')
    },
    submitForm() {
      this.$emit('submit', this.getFormData())
    },
    getFormData() {
      if (this.fApi && typeof this.fApi.formData === 'function') {
        return this.fApi.formData()
      }
      return this.formData
    },
    setFieldValue(prop, value) {
      this.$set(this.formData, prop, value)
      if (this.fApi && typeof this.fApi.setValue === 'function') {
        this.fApi.setValue(prop, value)
      }
      this.$emit('input', this.formData)
    }
  }
}
</script>

<style lang="scss" scoped>
@import '~@/styles/variables.scss';
@import '~@/styles/mixin.scss';

.fc-form-card {
  @include responsive-container;

  margin-bottom: 16px;

  .card-header {
    display: flex;
    align-items: center;
    justify-content: space-between;

    &.is-clickable {
      cursor: pointer;
    }
  }

  .header-left {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
  }

  .card-title {
    font-weight: 600;
  }

  .filled-summary {
    margin-left: 8px;
  }

  .expand-button {
    border: 0;
    background: transparent;
    cursor: pointer;
    transition: transform 0.2s;

    &.is-expanded {
      transform: rotate(180deg);
    }
  }

  .fc-form-body {
    padding: 16px;
  }

  .fc-form-empty {
    padding: 24px 0;
    text-align: center;
    color: #909399;
  }

  .fc-form-actions {
    display: flex;
    justify-content: flex-end;
    flex-wrap: wrap;
  }

  @include respond-to(phone) {
    .fc-form-body {
      padding: 8px;
    }
  }
}
</style>

<template>
  <component
    :is="activeComponent"
    ref="renderer"
    :value="formData"
    :config="config"
    :title="title"
    :form-props="formProps"
    :custom-components="customComponents"
    v-on="forwardedListeners"
    @engine-error="handleEngineError"
  >
    <template v-for="(_, slotName) in $scopedSlots" #[slotName]="slotData">
      <slot :name="slotName" v-bind="slotData" />
    </template>
  </component>
</template>

<script>
import DynamicForm from '@/components/DynamicForm/index.vue'
import FcFormRenderer from './index.vue'
import {shouldFallback, shouldUseFc} from '@/utils/formCreateFlag'

export default {
  name: 'FormEngineRouter',
  components: {
    DynamicForm,
    FcFormRenderer
  },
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
    },
    configName: {
      type: String,
      default: ''
    },
    engineOverride: {
      type: String,
      default: ''
    }
  },
  data() {
    return {
      forceLegacy: false,
      formData: this.value
    }
  },
  computed: {
    hasLayoutSlots() {
      return Object.keys(this.$scopedSlots || {}).some(name => {
        return name === 'default' || name.indexOf('form-item-') === 0
      })
    },
    useFc() {
      if (this.forceLegacy) {
        return false
      }
      return shouldUseFc(this.configName, this.config, this.engineOverride, {
        hasLayoutSlots: this.hasLayoutSlots
      })
    },
    activeComponent() {
      return this.useFc ? 'FcFormRenderer' : 'DynamicForm'
    },
    forwardedListeners() {
      return Object.assign({}, this.$listeners, {
        input: value => {
          this.formData = value
          this.$emit('input', value)
        }
      })
    }
  },
  watch: {
    value: {
      handler(value) {
        this.formData = value
      },
      deep: true
    }
  },
  methods: {
    handleEngineError() {
      if (shouldFallback()) {
        this.forceLegacy = true
        this.$message.warning(this.$t('formEngine.engineFallback'))
      }
    },
    validate(callback) {
      const renderer = this.$refs.renderer
      return renderer && typeof renderer.validate === 'function' ? renderer.validate(callback) : undefined
    },
    validateField(props, callback) {
      const renderer = this.$refs.renderer
      return renderer && typeof renderer.validateField === 'function' ? renderer.validateField(props, callback) : undefined
    },
    clearValidate(props) {
      const renderer = this.$refs.renderer
      if (renderer && typeof renderer.clearValidate === 'function') {
        renderer.clearValidate(props)
      }
    },
    resetForm() {
      const renderer = this.$refs.renderer
      if (renderer && typeof renderer.resetForm === 'function') {
        renderer.resetForm()
      }
    },
    submitForm() {
      const renderer = this.$refs.renderer
      if (renderer && typeof renderer.submitForm === 'function') {
        renderer.submitForm()
      }
    },
    getFormData() {
      const renderer = this.$refs.renderer
      return renderer && typeof renderer.getFormData === 'function' ? renderer.getFormData() : this.formData
    },
    setFieldValue(prop, value) {
      const renderer = this.$refs.renderer
      if (renderer && typeof renderer.setFieldValue === 'function') {
        renderer.setFieldValue(prop, value)
        return
      }
      this.$set(this.formData, prop, value)
    }
  }
}
</script>

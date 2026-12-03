<template>
  <fc-designer
    ref="designer"
    v-bind="designerProps"
    @change="handleChange"
  />
</template>

<script>
import {registerCustomComponents} from './customComponents'
import {createPersistableConfig, fromFcRule, toFcRule} from './ruleConverter'

export default {
  name: 'FcFormDesigner',
  props: {
    value: {
      type: Object,
      default: () => ({})
    },
    height: {
      type: String,
      default: '600px'
    },
    customComponents: {
      type: Object,
      default: () => ({})
    },
    menu: {
      type: Array,
      default: () => []
    }
  },
  computed: {
    designerProps() {
      const props = { height: this.height }
      if (Array.isArray(this.menu) && this.menu.length > 0) {
        props.menu = this.menu
      }
      return props
    }
  },
  watch: {
    value: {
      handler(value) {
        this.applyValue(value)
      },
      deep: true
    },
    customComponents: {
      handler() {
        this.applyCustomComponents()
      },
      deep: true
    }
  },
  mounted() {
    this.applyValue(this.value)
  },
  methods: {
    applyCustomComponents() {
      registerCustomComponents(this.customComponents)
    },
    applyValue(value) {
      this.applyCustomComponents()
      this.setRawRule(this.extractRule(value))
    },
    extractRule(value) {
      if (!value) {
        return []
      }
      const marker = value.props ? value.props.__fc : null
      if (marker && Array.isArray(marker.rule)) {
        return marker.rule
      }
      if (Array.isArray(value.rule)) {
        return value.rule
      }
      if (Array.isArray(value.fields)) {
        return toFcRule(value, { id: value.id }).rule
      }
      return []
    },
    getRawRule() {
      const designer = this.$refs.designer
      if (!designer) {
        return []
      }
      if (typeof designer.getRule === 'function') {
        return designer.getRule() || []
      }
      if (typeof designer.getJson === 'function') {
        return designer.getJson() || []
      }
      if (Array.isArray(designer.rule)) {
        return designer.rule
      }
      return []
    },
    setRawRule(rule) {
      const designer = this.$refs.designer
      if (!designer) {
        return
      }
      if (typeof designer.setRule === 'function') {
        designer.setRule(rule)
        return
      }
      if (typeof designer.setJson === 'function') {
        designer.setJson(rule)
        return
      }
      if (Array.isArray(designer.rule)) {
        designer.rule = rule
      }
    },
    getData() {
      const rule = this.getRawRule()
      const envelope = fromFcRule(rule, {
        id: this.value && this.value.id,
        title: this.value && this.value.title
      })
      return {
        legacyConfig: createPersistableConfig(envelope, envelope.legacyConfig),
        fcRule: envelope.rule
      }
    },
    setRule(rule) {
      this.setRawRule(rule)
    },
    clear() {
      this.setRawRule([])
    },
    handleChange() {
      this.$emit('change', this.getData())
    }
  }
}
</script>

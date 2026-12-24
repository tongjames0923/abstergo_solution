<template>
  <el-select
    :value="value"
    multiple
    filterable
    remote
    reserve-keyword
    class="urs"
    :remote-method="search"
    :loading="loading"
    :placeholder="placeholder"
    @input="handleInput"
  >
    <el-option
      v-for="option in options"
      :key="option.value"
      :label="option.label"
      :value="option.value"
    />
  </el-select>
</template>

<script>
import {adminQueryUser} from '@/api/admin_user'

/**
 * 远程用户多选组件
 * <p>
 * 按用户名关键字远程查询系统用户（adminQueryUser），已选项始终保留在选项列表中维持回显标签；
 * 串行令牌防止乱序响应覆盖结果。主发布表单与指定重发弹窗共用，避免重复维护搜索逻辑。
 * </p>
 */
export default {
  name: 'UserRemoteSelect',
  props: {
    /**
     * 已选用户名列表
     */
    value: {
      type: Array,
      default: () => []
    },
    /**
     * 输入框占位文案
     */
    placeholder: {
      type: String,
      default: ''
    }
  },
  data() {
    return {
      options: [],
      loading: false,
      searchSeq: 0
    }
  },
  watch: {
    value: {
      immediate: true,
      handler(val) {
        this.syncSelected(val)
      }
    }
  },
  methods: {
    handleInput(val) {
      this.$emit('input', val)
    },
    /**
     * 将当前已选用户名并入选项列表，保证远程搜索前标签可回显
     */
    syncSelected(value) {
      const selected = Array.isArray(value) ? value : []
      const merged = this.options.slice()
      selected.forEach(username => {
        if (username && !merged.some(option => option.value === username)) {
          merged.push({ value: username, label: username })
        }
      })
      this.options = merged
    },
    /**
     * 远程搜索用户（按用户名过滤，分页取前 20 条）
     */
    async search(keyword) {
      const seq = ++this.searchSeq
      this.loading = true
      try {
        const res = await adminQueryUser({ userName: keyword || undefined }, 1, 20)
        if (seq !== this.searchSeq) {
          return
        }
        const list = (res.data && res.data.data) || []
        const fetched = list
          .filter(item => item && item.userName)
          .map(item => ({
            value: item.userName,
            label: item.nickName ? item.nickName + ' (' + item.userName + ')' : item.userName
          }))
        const selected = Array.isArray(this.value) ? this.value : []
        const merged = this.options.filter(option => selected.includes(option.value))
        fetched.forEach(option => {
          if (!merged.some(existing => existing.value === option.value)) {
            merged.push(option)
          }
        })
        selected.forEach(username => {
          if (username && !merged.some(option => option.value === username)) {
            merged.push({ value: username, label: username })
          }
        })
        this.options = merged
      } catch (e) {
        console.warn('[notify-admin] 用户搜索失败', e)
      } finally {
        if (seq === this.searchSeq) {
          this.loading = false
        }
      }
    }
  }
}
</script>

<style lang="scss" scoped>
.urs {
  width: 100%;
}
</style>

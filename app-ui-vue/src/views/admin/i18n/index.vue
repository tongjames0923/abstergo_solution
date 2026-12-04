<template>
  <div class="app-container">
    <el-button
      class="refresh-cache-btn"
      icon="el-icon-refresh"
      :loading="refreshing"
      @click="handleRefreshCache"
    >{{ $t('i18nMessage.refreshCache') }}</el-button>
    <i18n-message-admin-view />
  </div>
</template>

<script>
import I18nMessageAdminView from '@/components/I18nMessageAdminView/index.vue'
import {refreshI18nMessageCache} from '@/api/i18n'

export default {
  name: 'I18nMessageManagement',
  components: {
    I18nMessageAdminView
  },
  data() {
    return {
      refreshing: false
    }
  },
  methods: {
    async handleRefreshCache() {
      this.refreshing = true
      try {
        await refreshI18nMessageCache()
        this.$message.success(this.$t('i18nMessage.cacheRefreshSuccess'))
      } catch (error) {
        this.$message.error(this.$t('i18nMessage.cacheRefreshFailed'))
      } finally {
        this.refreshing = false
      }
    }
  }
}
</script>

<style scoped>
.refresh-cache-btn {
  margin-bottom: 12px;
}
</style>

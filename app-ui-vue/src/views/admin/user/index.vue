<template>
  <div class="user-page">
    <div class="user-page-inner">
      <user-admin-view />
    </div>
  </div>
</template>
<script lang="ts">
import Vue from 'vue'
import UserAdminView from '@/components/UserAdminView/index.vue'

export default Vue.extend({
  name: 'AdminUser',
  components: { UserAdminView }
})
</script>

<style lang="scss" scoped>
@import '~@/styles/variables.scss';

.user-page {
  min-height: calc(100vh - 44px);
  background: linear-gradient(135deg, #f5f5f7 0%, #e8e8ed 50%, #f0f0f3 100%);
  padding: 12px;
  position: relative;
  overflow-x: hidden;
}

.user-page-inner {
  position: relative;
  z-index: 1;
  background: rgba(255, 255, 255, 0.7);
  backdrop-filter: blur(20px);
  -webkit-backdrop-filter: blur(20px);
  border-radius: 16px;
  border: 1px solid rgba(255, 255, 255, 0.6);
  box-shadow:
    0 4px 16px rgba(0, 0, 0, 0.06),
    0 1px 4px rgba(0, 0, 0, 0.04),
    inset 0 1px 0 rgba(255, 255, 255, 0.8);
  height: calc(100vh - 106px);
  overflow: hidden;

  ::v-deep .user-management {
    height: 100%;
    min-height: 0;
    padding: 12px;
    background-color: transparent;
  }

  ::v-deep .quick-use-management-view {
    padding: 0;

    // 顶部压缩：标题行与查询表单紧贴，去掉多余留白
    > .header-section {
      margin-bottom: 4px;

      .header-content {
        min-height: 28px;
      }
    }

    > .search-card {
      margin-bottom: 6px;

      ::v-deep .el-card__body {
        padding: 0 12px;
      }

      ::v-deep .card-header {
        padding: 0;
      }

      ::v-deep .card-title {
        font-size: 12px;
      }
    }
  }
}
</style>

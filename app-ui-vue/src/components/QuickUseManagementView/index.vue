<template>
  <div class="quick-use-management-view">
    <div ref="headerSection" class="header-section">
      <div class="header-content">
        <h2 class="main-title">{{ mainTitle }}</h2>
        <div class="header-actions">
          <el-button
            v-if="addFormConfigName"
            type="primary"
            icon="el-icon-plus"
            class="add-button"
            @click="showAddDialog"
          >
            {{ addButtonText || $t('common.add') }}
          </el-button>

          <!-- 导入按钮：仅在绑定 dataHandlerId 时出现 -->
          <el-button
            v-if="dataHandlerId"
            type="warning"
            icon="el-icon-upload2"
            class="import-button"
            @click="handleOpenImport"
          >
            {{ $t('dataHandle.import') }}
          </el-button>

          <!-- 添加导出按钮 -->
          <el-button
            type="success"
            icon="el-icon-download"
            class="export-button"
            @click="handleExport"
          >
            {{ $t('common.exportExcel') }}
          </el-button>
        </div>
      </div>
    </div>

    <el-card ref="searchCard" class="search-card" shadow="never">
      <DynamicFormWithApi
        ref="dynamicForm"
        :title="searchFormTitle"
        :config-name="configName"
        @submit="handleSubmit"
        @reset="handleReset"
      />
    </el-card>

    <el-card class="table-card" shadow="never">
      <div slot="header" class="table-header">
        <span class="table-header-title">{{ $t('common.dataList') }}</span>
        <div class="table-header-actions">
          <el-button
            icon="el-icon-refresh"
            circle
            size="mini"
            :title="$t('common.refreshData')"
            @click="refresh"
          />
        </div>
      </div>

      <DynamicTable
        ref="dynamicTable"
        v-bind="$attrs"
        :data-fetcher="fetchData"
        :columns.sync="internalColumns"
        :actions="actions"
        :auto-load="autoLoad"
        actions-fixed="right"
        actions-width="160px"
        size="small"
        border
        stripe
      >
        <!-- 自定义操作按钮插槽 -->
        <template #actions="{ row, $index }">
          <div class="table-actions">
            <el-button
              v-if="editFormConfigName && editHandler"
              size="mini"
              type="primary"
              plain
              :disabled="isEditDisabled(row, $index)"
              @click="handleEdit(row, $index)"
            >
              {{ editActionButtonText || $t('common.edit') }}
            </el-button>

            <el-button
              v-if="deleteHandler"
              size="mini"
              type="danger"
              plain
              :disabled="isDeleteDisabled(row, $index)"
              @click="handleDelete(row, $index)"
            >
              {{ deleteActionButtonText || $t('common.delete') }}
            </el-button>
            <!-- 兼容旧版actions插槽 -->
            <slot name="actions" :row="row" :index="$index" />
            <!-- 更多功能按钮 -->
            <template v-if="$scopedSlots['actions-dropdown']">
              <el-dropdown @command="handleActionCommand($event, row, $index)">
                <el-button size="mini" type="primary" plain>
                  {{ $t('common.moreActions') }}<i class="el-icon-arrow-down el-icon--right" />
                </el-button>
                <el-dropdown-menu>
                  <slot name="actions-dropdown" :row="row" :index="$index" />
                </el-dropdown-menu>
              </el-dropdown>
            </template>

          </div>
        </template>
      </DynamicTable>
    </el-card>

    <!-- 通用弹窗 -->
    <el-dialog
      :title="dialogTitle"
      :visible.sync="dialogVisible"
      :modal="true"
      :close-on-click-modal="true"
      :modal-append-to-body="false"
      class="form-dialog"
      :fullscreen="isMobile"
      :width="dialogWidth"
      @close="handleDialogClose"
    >
      <DynamicFormWithApi
        v-if="dialogVisible"
        ref="commonForm"
        :config-name="currentFormConfigName"
        :value="editFormData"
      >
        <template #actions="{ formData }">
          <div class="dialog-actions">
            <el-button @click="handleDialogClose">{{ $t('common.cancel') }}</el-button>
            <el-button type="primary" @click="handleDialogSubmit(formData)">{{ $t('common.save') }}</el-button>
          </div>
        </template>
      </DynamicFormWithApi>
    </el-dialog>

    <!-- 数据导入弹窗 -->
    <el-dialog
      :title="$t('dataHandle.import')"
      :visible.sync="importDialogVisible"
      :modal="true"
      :close-on-click-modal="false"
      :width="isMobile ? '100%' : '520px'"
      class="import-dialog"
      @close="handleImportDialogClose"
    >
      <p class="import-tip">{{ $t('dataHandle.importTip') }}</p>
      <el-button
        type="text"
        icon="el-icon-document"
        class="import-template-link"
        @click="handleDownloadTemplate"
      >
        {{ $t('dataHandle.downloadTemplate') }}
      </el-button>
      <PresetHandlerUploader
        v-if="importDialogVisible"
        ref="importUploader"
        :handler-id="dataHandlerId"
        :upload-tip="$t('dataHandle.onlyCsv')"
        @success="handleImportSuccess"
      />
      <div slot="footer" class="dialog-actions">
        <el-button @click="handleImportDialogClose">{{ $t('common.cancel') }}</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import DynamicFormWithApi from '@/components/DynamicForm/DynamicFormWithApi'
import DynamicTable from '@/components/DynamicTable'
import PresetHandlerUploader from '@/components/DataHandleUpload/PresetHandlerUploader'
import {downloadHandlerTemplate} from '@/api/data-handle'
import ResponsiveMixin from '@/mixins/responsive'
import {exportTableToExcel} from '@/utils/excel' // 导入Excel导出工具函数

export default {
  name: 'QuickUseManagementView',
  components: {
    DynamicFormWithApi,
    DynamicTable,
    PresetHandlerUploader
  },
  // 设备档位由响应式契约 mixin 提供，与全站判定同源
  mixins: [ResponsiveMixin],
  // 关闭根元素属性透传：$attrs 全部转发给内部 DynamicTable（如 cardFields/titleField/responsive）
  inheritAttrs: false,
  props: {
    // 主标题
    mainTitle: {
      type: String,
      default: '管理'
    },
    // 新增按钮文本
    addButtonText: {
      type: String,
      default: '新增'
    },
    // 搜索表单标题
    searchFormTitle: {
      type: String,
      default: '查询'
    },
    // 搜索表单配置名称（必填）
    configName: {
      type: String,
      required: true
    },
    // 数据导入处理器ID，传入后显示导入按钮
    dataHandlerId: {
      type: String,
      default: ''
    },
    // 表格列配置
    columns: {
      type: Array,
      default: () => [],
      validator(value) {
        return Array.isArray(value)
      }
    },
    // 删除按钮文本
    deleteActionButtonText: {
      type: String,
      default: '删除'
    },
    // 编辑按钮文本
    editActionButtonText: {
      type: String,
      default: '编辑'
    },
    // 表格操作按钮配置
    actions: {
      type: Array,
      default: () => []
    },
    // 是否自动加载数据
    autoLoad: {
      type: Boolean,
      default: true
    },
    // 查询处理器（必填）
    searchHandler: {
      type: Function,
      required: true
    },
    // 新增表单配置名称
    addFormConfigName: {
      type: String,
      default: ''
    },
    // 新增表单标题
    addFormTitle: {
      type: String,
      default: '新增'
    },
    // 新增处理器
    addHandler: {
      type: Function,
      default: null
    },
    // 编辑表单配置名称
    editFormConfigName: {
      type: String,
      default: ''
    },
    // 编辑表单标题
    editFormTitle: {
      type: String,
      default: '编辑'
    },
    // 编辑处理器
    editHandler: {
      type: Function,
      default: null
    },
    // 编辑按钮禁用判断函数
    editable: {
      type: Function,
      default: null
    },
    // 删除处理器
    deleteHandler: {
      type: Function,
      default: null
    },
    // 删除按钮禁用判断函数
    deleteable: {
      type: Function,
      default: null
    },
    // 删除确认文本生成函数
    deleteConfirmText: {
      type: Function,
      default: null
    },
    // 查询参数转换器
    queryTransformer: {
      type: Function,
      default: null
    },
    // 排序参数转换器
    sortTransformer: {
      type: Function,
      default: null
    },
    // 分页参数转换器
    pageTransformer: {
      type: Function,
      default: null
    }
  },
  data() {
    return {
      searchForm: {},
      dialogVisible: false,
      importDialogVisible: false,
      dialogType: 'add',
      editFormData: {},
      internalColumns: [],
      windowWidth: window.innerWidth,
      originalData: [] // 存储原始数据
    }
  },
  computed: {
    // 手机档统一由响应式契约 mixin 判定（与 store 的 device 真源一致）
    isMobile() {
      return this.isPhone
    },

    // 弹窗宽度按精确视口宽度分档（四档，非设备档位，保留像素判定）
    dialogWidth() {
      if (this.windowWidth < 768) {
        return '90%'
      } else if (this.windowWidth < 1200) {
        return '75%'
      } else {
        return '60%'
      }
    },

    // 弹窗标题
    dialogTitle() {
      return this.dialogType === 'add' ? this.addFormTitle : this.editFormTitle
    },

    // 当前表单配置名称
    currentFormConfigName() {
      return this.dialogType === 'add' ? this.addFormConfigName : this.editFormConfigName
    }
  },
  watch: {
    // 监听 columns 变化并更新 internalColumns
    columns: {
      handler(newColumns) {
        this.internalColumns = [...newColumns]
      },
      immediate: true
    }
  },
  mounted() {
    window.addEventListener('resize', this.handleResize)
  },
  beforeDestroy() {
    window.removeEventListener('resize', this.handleResize)
  },
  methods: {
    // 检查编辑按钮是否禁用
    isEditDisabled(row, index) {
      return this.editable != null && !this.editable(row, index)
    },

    // 检查删除按钮是否禁用
    isDeleteDisabled(row, index) {
      return this.deleteable != null && !this.deleteable(row, index)
    },

    // 处理窗口大小变化
    handleResize() {
      this.windowWidth = window.innerWidth
    },

    // 更新列配置的方法
    updateColumns(newColumns) {
      this.internalColumns = [...newColumns]
      this.$emit('update:columns', newColumns)
    },

    handleSubmit(data) {
      this.searchForm = data
      // 重置分页到第一页
      this.resetPagination()
      this.$refs.dynamicTable.refresh()
    },
    handleReset() {
      this.searchForm = {}
      this.$refs.dynamicTable.refresh()
      this.$emit('reset')
    },
    // 数据获取方法
    async fetchData(params) {
      try {
        // 处理查询参数
        const queryData = this.transformQueryParams(params.query || {})

        // 处理排序参数
        const sortData = this.transformSortParams(params.sort || {})

        // 处理分页参数
        const pageData = this.transformPageParams(params.pagination || {})

        // 构造最终的查询参数对象
        // query+sort作为body参数
        const bodyParams = {
          ...queryData,
          ...sortData
        }

        // page作为查询参数
        const requestParams = {
          ...pageData
        }

        // 调用传入的searchHandler方法获取数据
        let result = await this.searchHandler(bodyParams, requestParams)
        result = result.data
        // 确保返回的数据格式符合DynamicTable的要求
        const tableResult = {
          data: Array.isArray(result.data) ? result.data : [],
          total: result.total || 0
        }

        // 保存原始数据用于导出
        this.originalData = Array.isArray(result.data) ? [...result.data] : []

        return tableResult
      } catch (error) {
        console.error('数据获取失败:', error)
        this.$emit('load-error', error)
        return {
          data: [],
          total: 0
        }
      }
    },

    // 转换查询参数
    transformQueryParams(queryParams) {
      if (typeof this.queryTransformer === 'function') {
        return this.queryTransformer({
          ...queryParams,
          ...this.searchForm
        })
      }
      return {
        ...queryParams,
        ...this.searchForm
      }
    },

    // 转换排序参数
    transformSortParams(sortParams) {
      if (typeof this.sortTransformer === 'function') {
        return this.sortTransformer(sortParams)
      }

      if (sortParams.prop && sortParams.order) {
        const direction = sortParams.order === 'ascending' ? 'ASC' : 'DESC'
        return {
          [`${sortParams.prop}Order`]: direction
        }
      }
      return {}
    },

    // 转换分页参数
    transformPageParams(pageParams) {
      if (typeof this.pageTransformer === 'function') {
        return this.pageTransformer(pageParams)
      }
      return {
        pageNum: pageParams.page,
        pageSize: pageParams.size
      }
    },

    // 刷新表格数据
    refresh() {
      this.$refs.dynamicTable.refresh()
    },

    // 获取选中行数据
    getSelection() {
      return this.$refs.dynamicTable.getSelection()
    },

    // 清空选中状态
    clearSelection() {
      this.$refs.dynamicTable.clearSelection()
    },

    // 显示新增弹窗
    showAddDialog() {
      this.dialogType = 'add'
      this.editFormData = {}
      this.dialogVisible = true
    },

    // 处理表单提交
    async handleDialogSubmit(formData) {
      const isAdd = this.dialogType === 'add'
      const handler = isAdd ? this.addHandler : this.editHandler
      const successEvent = isAdd ? 'add-success' : 'edit-success'
      const errorEvent = isAdd ? 'add-error' : 'edit-error'

      if (!handler || typeof handler !== 'function') {
        console.warn(`未提供 ${isAdd ? 'addHandler' : 'editHandler'} 方法`)
        // 消息提示由后端统一控制
        return
      }

      try {
        await handler(formData)
        this.dialogVisible = false
        this.$emit(successEvent, formData)
        this.refresh()
      } catch (error) {
        console.error('操作失败:', error)
        this.$emit(errorEvent, error)
      }
    },

    // 显示编辑弹窗
    showEditDialog(rowData) {
      this.dialogType = 'edit'
      this.editFormData = { ...rowData }
      this.dialogVisible = true
    },

    // 处理编辑
    handleEdit(row, index) {
      this.showEditDialog(row)
    },

    handleDelete(row, index) {
      const confirmText = this.deleteConfirmText
        ? this.deleteConfirmText(row, index)
        : this.$t('user.confirmDelete')
      this.$confirm(confirmText, this.$t('common.tip'), {
        confirmButtonText: this.$t('common.confirm'),
        cancelButtonText: this.$t('common.cancel'),
        type: 'warning'
      }).then(async() => {
        // 如果提供了删除处理器，则调用它
        if (this.deleteHandler && typeof this.deleteHandler === 'function') {
          await this.deleteHandler(row)
          this.$emit('delete-success', row)
          // 刷新表格数据
          this.refresh()
        } else {
          console.warn('未提供 deleteHandler 方法')
          // 消息提示由后端统一控制
        }
      }).catch(() => {
        // 用户取消删除
        this.$emit('delete-cancel')
      })
    },

    // 处理操作命令
    handleActionCommand(command, row, index) {
      this.$emit('action-command', { command, row, index })
    },

    // 处理弹窗关闭
    handleDialogClose() {
      this.$refs.commonForm && this.$refs.commonForm.resetForm()
      const cancelEvent = this.dialogType === 'add' ? 'add-cancel' : 'edit-cancel'
      this.$emit(cancelEvent)
      this.dialogVisible = false
    },

    // 重置分页到第一页
    resetPagination() {
      if (this.$refs.dynamicTable) {
        this.$refs.dynamicTable.pageParams.page = 1
        // 同时触发页码变更事件，确保UI同步更新
        this.$refs.dynamicTable.$emit('update:currentPage', 1)
        this.$refs.dynamicTable.$emit('current-page-change', 1)
      }
    },

    // 打开导入弹窗
    handleOpenImport() {
      this.importDialogVisible = true
    },

    // 关闭导入弹窗并重置上传状态
    handleImportDialogClose() {
      this.importDialogVisible = false
      if (this.$refs.importUploader) {
        this.$refs.importUploader.reset()
      }
    },

    // 下载当前处理器提供的示例模板
    async handleDownloadTemplate() {
      try {
        await downloadHandlerTemplate(this.dataHandlerId)
      } catch (error) {
        this.$message.error(this.$t('dataHandle.downloadTemplateFailed'))
      }
    },

    // 导入成功后刷新表格并关闭弹窗
    handleImportSuccess() {
      this.$message.success(this.$t('dataHandle.importSuccess'))
      this.handleImportDialogClose()
      this.refresh()
    },

    // 导出功能 - 使用原始数据
    async handleExport() {
      try {
        if (!this.originalData || this.originalData.length === 0) {
          this.$message.warning(this.$t('common.noExportData'))
          return
        }

        // 数据量限制提醒
        if (this.originalData.length > 5000) {
          const confirm = await this.$confirm(
            this.$t('common.largeDataConfirm', { count: this.originalData.length }),
            this.$t('common.tip'),
            {
              confirmButtonText: this.$t('common.continueExport'),
              cancelButtonText: this.$t('common.cancel'),
              type: 'warning'
            }
          )
          if (!confirm) return
        }

        // 准备列配置用于导出
        const exportColumns = this.columns.filter(col => col.prop) // 只导出有prop的列

        // 调用导出函数，使用原始数据
        exportTableToExcel(this.originalData, exportColumns, this.mainTitle + this.$t('common.queryData'))

        this.$message.success(this.$t('common.exportSuccess', { count: this.originalData.length }))
      } catch (error) {
        console.error('导出失败:', error)
        this.$message.error(this.$t('common.exportFailed'))
      }
    }
  }
}
</script>

<style lang="scss" scoped>
.quick-use-management-view {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  padding: 12px;
  box-sizing: border-box;
  overflow: hidden;

  .header-section {
    flex: 0 0 auto;
    margin-bottom: 6px;

    .header-content {
      display: flex;
      justify-content: space-between;
      align-items: center;
      flex-wrap: wrap;
      min-height: 32px;

      .main-title {
        font-size: 17px;
        font-weight: 600;
        margin: 0;
        color: #303133;
        line-height: 1.2;
        letter-spacing: -0.01em;
        position: relative;
        padding-left: 10px;

        &::before {
          content: '';
          position: absolute;
          left: 0;
          top: 50%;
          transform: translateY(-50%);
          width: 3px;
          height: 15px;
          background: linear-gradient(180deg, #3b82f6 0%, #1d4ed8 100%);
          border-radius: 2px;
        }
      }

      .header-actions {
        display: flex;
        align-items: center;
        gap: 8px;

        .add-button,
        .export-button,
        .import-button {
          height: 28px;
          padding: 0 12px;
          font-size: 13px;
          border-radius: 4px;
        }
      }
    }
  }

  .search-card {
    flex: 0 0 auto;
    margin-bottom: 6px;
    border-radius: 6px;
    box-shadow: 0 1px 8px 0 rgba(0, 0, 0, 0.03);
    overflow-y: auto;
    scrollbar-width: none;
    -ms-overflow-style: none;

    &::-webkit-scrollbar {
      display: none;
    }

    ::v-deep .el-card__body {
      padding: 0 12px 4px;
    }

    // 覆盖DynamicForm组件的紧凑样式
    ::v-deep .dynamic-form-card {
      margin-bottom: 0;
      background: transparent;
      border-radius: 0;
      border: none;
      box-shadow: none;
    }

    ::v-deep .dynamic-form-card .el-card__header {
      padding: 0;
    }

    ::v-deep .dynamic-form-card .el-card__body {
      padding: 0;
    }

    ::v-deep .card-header {
      padding: 2px 0 4px;
      background: transparent;
      border-bottom: none;
    }

    ::v-deep .card-title {
      font-size: 13px;
      padding-left: 8px;
    }

    ::v-deep .card-title::before {
      height: 12px;
    }

    ::v-deep .expand-button {
      width: 22px;
      height: 22px;
    }

    ::v-deep .dynamic-form-row {
      margin-left: -5px;
      margin-right: -5px;
      padding: 2px 0;
    }

    ::v-deep .dynamic-form-col {
      padding-left: 5px;
      padding-right: 5px;
      margin-bottom: 2px;
      animation: none;
      opacity: 1;
    }

    ::v-deep .dynamic-form-item .el-form-item__label {
      font-size: 13px;
      padding-right: 8px;
    }

    ::v-deep .form-actions {
      padding: 2px 0 2px;
      margin-top: 0;
      border-top: none;
    }

    ::v-deep .form-actions .el-button {
      min-width: 60px;
      padding: 5px 10px;
      font-size: 12px;
    }

    ::v-deep .dynamic-form-component {
      border-radius: 4px !important;
    }

    ::v-deep .el-input__inner {
      height: 30px;
      line-height: 30px;
    }

    ::v-deep .el-input__icon {
      line-height: 30px;
    }

    ::v-deep .el-range-editor--medium.el-input__inner {
      height: 30px;
      padding: 0 8px;
    }

    ::v-deep .el-range-editor .el-range-input {
      font-size: 13px;
    }

    ::v-deep .el-range-editor--small .el-range-input {
      font-size: 12px;
    }
  }

  .table-card {
    flex: 1;
    min-height: 0;
    border-radius: 6px;
    box-shadow: 0 1px 8px 0 rgba(0, 0, 0, 0.03);
    display: flex;
    flex-direction: column;

    ::v-deep .el-card {
      flex: 1;
      min-height: 0;
      display: flex;
      flex-direction: column;
    }

    ::v-deep .el-card__header {
      flex: 0 0 auto;
      padding: 6px 12px;
      border-bottom: 1px solid #ebeef5;
    }

    ::v-deep .el-card__body {
      flex: 1;
      min-height: 0;
      overflow: hidden;
      padding: 6px 8px;
      display: flex;
      flex-direction: column;
      scrollbar-width: none;
      -ms-overflow-style: none;

      &::-webkit-scrollbar {
        display: none;
      }
    }

    .table-header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 0;
      margin-bottom: 0;

      .table-header-title {
        font-weight: 600;
        color: #303133;
        font-size: 13px;
        position: relative;
        padding-left: 8px;

        &::before {
          content: '';
          position: absolute;
          left: 0;
          top: 50%;
          transform: translateY(-50%);
          width: 3px;
          height: 12px;
          background: linear-gradient(180deg, #3b82f6 0%, #1d4ed8 100%);
          border-radius: 2px;
        }
      }

      .table-header-actions {
        display: flex;
        gap: 6px;
      }
    }
  }

  .table-actions {
    display: flex;
    gap: 4px;
    flex-wrap: wrap;
    justify-content: center;
    align-items: center;

    ::v-deep .el-button + .el-button {
      margin-left: 0;
    }

    ::v-deep .el-button--mini {
      padding: 4px 8px;
      font-size: 12px;
    }
  }

  .dialog-actions {
    display: flex;
    justify-content: flex-end;
    gap: 10px;
    padding: 0 16px 16px;
  }

  .import-dialog {
    .import-tip {
      margin: 0 0 8px;
      font-size: 12px;
      color: #606266;
      line-height: 1.6;
    }

    .import-template-link {
      padding: 0;
      margin-bottom: 12px;
      font-size: 12px;
    }
  }

  // 弹窗紧凑化：保持现有色调，压缩纵向空间
  .form-dialog {
    ::v-deep .el-dialog {
      border-radius: 10px;
      overflow: hidden;
    }

    ::v-deep .el-dialog__header {
      padding: 12px 16px;
      border-bottom: 1px solid #f0f0f0;
      background: linear-gradient(135deg, rgba(255, 255, 255, 0.8) 0%, rgba(248, 250, 252, 0.9) 100%);

      .el-dialog__title {
        font-size: 14px;
        font-weight: 600;
        color: #1a1a2e;
      }
    }

    ::v-deep .el-dialog__body {
      padding: 12px 16px 4px;
    }

    // 弹窗内表单同样紧凑
    ::v-deep .dynamic-form-card {
      margin-bottom: 0;
      border: none;
      box-shadow: none;
    }

    ::v-deep .card-header {
      display: none;
    }

    ::v-deep .dynamic-form-col {
      margin-bottom: 8px;
      animation: none;
      opacity: 1;
    }
  }

  // 移动端适配
  @media (max-width: 768px) {
    padding: 8px;

    .header-section {
      margin-bottom: 8px;

      .header-content {
        .main-title {
          font-size: 18px;
        }
      }
    }

    .search-card, .table-card {
      ::v-deep .el-card__body {
        padding: 8px;
      }
    }

    .search-card {
      ::v-deep .dynamic-form-row {
        margin-left: -3px;
        margin-right: -3px;
        padding: 2px 0;
      }

      ::v-deep .dynamic-form-col {
        padding-left: 3px;
        padding-right: 3px;
        margin-bottom: 4px;
      }

      ::v-deep .form-actions .el-button {
        min-width: 60px;
        padding: 5px 10px;
        font-size: 12px;
      }
    }

    .table-card {
      ::v-deep .el-card__body {
        padding: 6px 4px;
      }
    }

    .table-actions {
      gap: 4px;

      ::v-deep .el-button {
        padding: 6px 10px;
        font-size: 12px;
      }
    }

    .form-dialog {
      ::v-deep .el-dialog__body {
        padding: 12px 16px;
      }
    }
  }
}
</style>

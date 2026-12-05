<template>
  <quick-use-management-view
    v-if="ready"
    ref="managementView"
    :main-title="$t('i18nMessage.title')"
    :config-name="searchFormKey"
    :search-handler="searchHandler"
    :columns="columns"
    title-field="messageKey"
    :card-fields="['messageLocale', 'messageValue', 'flag', 'updateTime']"
    :add-form-config-name="addFormKey"
    :add-handler="saveRow"
    :edit-form-config-name="editFormKey"
    :edit-handler="saveRow"
    :delete-handler="removeRow"
    :delete-confirm-text="deleteConfirmText"
  />
</template>

<script>
import QuickUseManagementView from '@/components/QuickUseManagementView/index.vue'
import {deleteI18nMessage, queryI18nMessages, saveI18nMessage} from '@/api/i18n'

const SEARCH_FORM_KEY = 'i18nMessageSearch'
const ADD_FORM_KEY = 'i18nMessageAdd'
const EDIT_FORM_KEY = 'i18nMessageEdit'

export default {
  name: 'I18nMessageAdminView',
  components: {
    QuickUseManagementView
  },
  data() {
    return {
      ready: false,
      searchFormKey: SEARCH_FORM_KEY,
      addFormKey: ADD_FORM_KEY,
      editFormKey: EDIT_FORM_KEY
    }
  },
  computed: {
    /**
     * 常用语言区域选项，允许用户直接输入新的 Locale
     */
    localeOptions() {
      return ['zh_CN', 'zh_TW', 'en_US', 'ja_JP', 'ko_KR']
        .map(locale => ({ label: locale, value: locale }))
    },

    /**
     * 状态选项，与 CommonFlagEnum 保持一致
     */
    statusOptions() {
      return [
        { label: this.$t('i18nMessage.active'), value: 1 },
        { label: this.$t('i18nMessage.inactive'), value: -1 }
      ]
    },

    /**
     * 表格列配置
     */
    columns() {
      return [
        { prop: 'messageKey', label: this.$t('i18nMessage.messageKey'), minWidth: 220 },
        { prop: 'messageLocale', label: this.$t('i18nMessage.messageLocale'), minWidth: 120 },
        { prop: 'messageValue', label: this.$t('i18nMessage.messageValue'), minWidth: 300 },
        {
          prop: 'flag',
          label: this.$t('i18nMessage.flag'),
          minWidth: 100,
          render: (h, scope) => {
            if (scope.row.flag === 1) {
              return <el-tag type='success'>{this.$t('i18nMessage.active')}</el-tag>
            } else if (scope.row.flag === -1) {
              return <el-tag type='warning'>{this.$t('i18nMessage.inactive')}</el-tag>
            } else {
              return <el-tag type='info'>{scope.row.flag}</el-tag>
            }
          }
        },
        { prop: 'createTime', label: this.$t('i18nMessage.createTime'), minWidth: 180 },
        { prop: 'updateTime', label: this.$t('i18nMessage.updateTime'), minWidth: 180 }
      ]
    }
  },
  created() {
    this.prepareFormConfigs()
  },
  methods: {
    /**
     * 注入搜索与新增/编辑动态表单配置
     */
    async prepareFormConfigs() {
      const configs = [
        {
          configName: SEARCH_FORM_KEY,
          config: this.buildSearchConfig()
        },
        {
          configName: ADD_FORM_KEY,
          config: this.buildEditConfig()
        },
        {
          configName: EDIT_FORM_KEY,
          config: this.buildEditConfig()
        }
      ]
      for (const item of configs) {
        await this.$store.dispatch('formConfigs/setFormConfig', item)
      }
      this.ready = true
    },

    /**
     * 构造搜索表单配置
     *
     * @returns {Object} 搜索表单配置
     */
    buildSearchConfig() {
      return {
        expandable: true,
        span: 8,
        labelWidth: '100px',
        fields: [
          {
            prop: 'messageKeyEquals',
            label: this.$t('i18nMessage.messageKey'),
            type: 'input',
            placeholder: this.$t('i18nMessage.messageKeyPlaceholder'),
            props: {
              clearable: true
            }
          },
          {
            prop: 'messageLocaleEquals',
            label: this.$t('i18nMessage.messageLocale'),
            type: 'select',
            placeholder: this.$t('i18nMessage.messageLocalePlaceholder'),
            props: {
              options: this.localeOptions,
              clearable: true,
              filterable: true,
              allowCreate: true,
              defaultFirstOption: true
            }
          },
          {
            prop: 'flagEquals',
            label: this.$t('i18nMessage.flag'),
            type: 'select',
            placeholder: this.$t('i18nMessage.flagPlaceholder'),
            props: {
              options: this.statusOptions,
              clearable: true
            }
          }
        ]
      }
    },

    /**
     * 构造新增与编辑表单配置
     *
     * @returns {Object} 编辑表单配置
     */
    buildEditConfig() {
      return {
        expandable: false,
        span: 24,
        labelWidth: '100px',
        fields: [
          {
            prop: 'messageKey',
            label: this.$t('i18nMessage.messageKey'),
            type: 'input',
            placeholder: this.$t('i18nMessage.messageKeyPlaceholder')
          },
          {
            prop: 'messageLocale',
            label: this.$t('i18nMessage.messageLocale'),
            type: 'select',
            placeholder: this.$t('i18nMessage.messageLocalePlaceholder'),
            props: {
              options: this.localeOptions,
              filterable: true,
              allowCreate: true,
              defaultFirstOption: true
            }
          },
          {
            prop: 'messageValue',
            label: this.$t('i18nMessage.messageValue'),
            type: 'input',
            placeholder: this.$t('i18nMessage.messageValuePlaceholder'),
            props: {
              type: 'textarea',
              rows: 4
            }
          },
          {
            prop: 'flag',
            label: this.$t('i18nMessage.flag'),
            type: 'select',
            placeholder: this.$t('i18nMessage.flagPlaceholder'),
            props: {
              options: this.statusOptions
            }
          }
        ]
      }
    },

    /**
     * 搜索处理器，适配 QuickUseManagementView 的分页约定
     *
     * @param {Object} bodyParams 查询与排序参数
     * @param {Object} requestParams 分页参数
     * @returns {Promise<Object>} 后端响应
     */
    async searchHandler(bodyParams, requestParams) {
      return queryI18nMessages(bodyParams, requestParams.pageNum, requestParams.pageSize)
    },

    /**
     * 保存新增或编辑数据
     *
     * @param {Object} formData 表单数据
     * @returns {Promise<Object>} 保存响应
     */
    async saveRow(formData) {
      return saveI18nMessage(formData)
    },

    /**
     * 删除消息
     *
     * @param {Object} row 当前行数据
     * @returns {Promise<Object>} 删除响应
     */
    async removeRow(row) {
      return deleteI18nMessage(row.id)
    },

    /**
     * 生成删除确认文案
     *
     * @param {Object} row 当前行数据
     * @returns {string} 删除确认文案
     */
    deleteConfirmText(row) {
      return this.$t('i18nMessage.confirmDelete', { code: row.messageKey })
    }
  }
}
</script>

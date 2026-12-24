<template>
  <el-dialog
    :visible="visible"
    :title="$t('notifyAdmin.resend.title')"
    width="760px"
    append-to-body
    class="rs-dialog"
    @close="close"
  >
    <div v-if="message" class="rs-body">
      <div class="rs-preview-col">
        <span class="rs-label">{{ $t('notifyAdmin.resend.original') }}</span>
        <notify-preview-card :form="previewForm" mode="center" />
        <p class="rs-origin-target">
          <i class="el-icon-position" />
          {{ $t('notifyAdmin.resend.originalTarget', { target: originalTargetText }) }}
        </p>
      </div>

      <div class="rs-target-col">
        <span class="rs-label">{{ $t('notifyAdmin.resend.target') }}</span>
        <div class="rs-seg">
          <button
            type="button"
            class="rs-seg-item"
            :class="{ 'is-active': targetForm.scope === 'all' }"
            @click="selectScope('all')"
          >
            <i class="el-icon-user-solid" />{{ $t('notifyAdmin.form.scopeAll') }}
          </button>
          <button
            type="button"
            class="rs-seg-item"
            :class="{ 'is-active': targetForm.scope === 'users' }"
            @click="selectScope('users')"
          >
            <i class="el-icon-user" />{{ $t('notifyAdmin.form.scopeUsers') }}
          </button>
        </div>

        <el-form
          ref="resendForm"
          :model="targetForm"
          :rules="formRules"
          label-position="top"
          size="small"
          class="rs-form"
          @submit.native.prevent
        >
          <el-form-item v-if="targetForm.scope === 'users'" prop="users" class="rs-form-item">
            <user-remote-select
              :value="targetForm.users"
              :placeholder="$t('notifyAdmin.form.usersPlaceholder')"
              @input="handleUsersInput"
            />
          </el-form-item>
        </el-form>

        <p class="rs-scope-tip">{{ targetTip }}</p>
        <p class="rs-note">
          <i class="el-icon-info" />
          {{ $t('notifyAdmin.resend.note') }}
        </p>
      </div>
    </div>

    <div slot="footer" class="rs-footer">
      <el-button size="small" :disabled="submitting" @click="close">
        {{ $t('notifyAdmin.resend.cancel') }}
      </el-button>
      <el-button size="small" type="primary" :loading="submitting" @click="submit">
        {{ submitting ? $t('notifyAdmin.resend.resending') : $t('notifyAdmin.resend.confirm') }}
      </el-button>
    </div>
  </el-dialog>
</template>

<script>
import NotifyPreviewCard from './NotifyPreviewCard.vue'
import UserRemoteSelect from './UserRemoteSelect.vue'
import {resolveTypeKey} from '@/push/message-display'
import {TOPIC_BROADCAST, TOPIC_USER_NAME_PREFIX} from '@/push/push-message'

/**
 * 指定重发弹窗
 * <p>
 * 基于已发送消息内容发起一次新的 notify 投递：可选全体用户或指定用户，
 * 默认按原消息 topic 还原目标（global.broadcast → 全体；user.name.x → 该用户），
 * 支持管理员改选目标后重发；重发会生成新的消息记录，不影响原消息与已读状态。
 * </p>
 */
export default {
  name: 'ResendDialog',
  components: {
    NotifyPreviewCard,
    UserRemoteSelect
  },
  props: {
    /**
     * 弹窗显隐（配合 .sync）
     */
    visible: {
      type: Boolean,
      default: false
    },
    /**
     * 待重发的已发送消息行
     */
    message: {
      type: Object,
      default: null
    },
    /**
     * 重发提交中
     */
    submitting: {
      type: Boolean,
      default: false
    }
  },
  data() {
    return {
      targetForm: {
        scope: 'all',
        users: []
      }
    }
  },
  computed: {
    previewForm() {
      const msg = this.message || {}
      return {
        title: msg.title || '',
        content: msg.content || '',
        type: resolveTypeKey(msg.type),
        priority: msg.priority || 'normal',
        url: msg.url || ''
      }
    },
    originalTargetText() {
      const topic = this.message && this.message.topic ? this.message.topic : ''
      if (!topic || topic === TOPIC_BROADCAST) {
        return this.$t('notifyAdmin.form.scopeAll')
      }
      if (topic.indexOf(TOPIC_USER_NAME_PREFIX) === 0) {
        return this.$t('notifyAdmin.history.scopeUser', {
          user: topic.slice(TOPIC_USER_NAME_PREFIX.length)
        })
      }
      return topic
    },
    targetTip() {
      return this.targetForm.scope === 'all'
        ? this.$t('notifyAdmin.resend.allTip')
        : this.$t('notifyAdmin.resend.usersTip')
    },
    formRules() {
      return {
        users: [
          {
            validator: (rule, value, callback) => {
              if (this.targetForm.scope === 'users' && (!value || !value.length)) {
                callback(new Error(this.$t('notifyAdmin.errors.usersEmpty')))
                return
              }
              callback()
            },
            trigger: 'change'
          }
        ]
      }
    }
  },
  watch: {
    visible(val) {
      if (val) {
        this.initTarget()
      }
    },
    message() {
      if (this.visible) {
        this.initTarget()
      }
    }
  },
  methods: {
    /**
     * 按原消息 topic 还原默认重发目标
     */
    initTarget() {
      const msg = this.message || {}
      const topic = msg.topic || ''
      if (!topic || topic === TOPIC_BROADCAST) {
        this.targetForm = { scope: 'all', users: [] }
      } else if (topic.indexOf(TOPIC_USER_NAME_PREFIX) === 0) {
        const username = topic.slice(TOPIC_USER_NAME_PREFIX.length).trim()
        this.targetForm = { scope: 'users', users: username ? [username] : [] }
      } else {
        this.targetForm = { scope: 'users', users: [] }
      }
      this.$nextTick(() => {
        if (this.$refs.resendForm) {
          this.$refs.resendForm.clearValidate()
        }
      })
    },
    selectScope(scope) {
      this.targetForm.scope = scope
      this.$nextTick(() => {
        if (this.$refs.resendForm) {
          this.$refs.resendForm.clearValidate('users')
        }
      })
    },
    handleUsersInput(val) {
      this.targetForm.users = val
      if (this.$refs.resendForm) {
        this.$refs.resendForm.validateField('users')
      }
    },
    submit() {
      this.$refs.resendForm.validate(valid => {
        if (!valid) {
          return
        }
        this.$emit('submit', {
          scope: this.targetForm.scope,
          users: (this.targetForm.users || []).slice()
        })
      })
    },
    close() {
      this.$emit('update:visible', false)
    }
  }
}
</script>

<style lang="scss" scoped>
@import '~@/styles/variables.scss';
@import '~@/styles/mixin.scss';

$ink: #1d1d1f;
$muted: #6e6e73;
$faint: #a1a1a6;
$line: rgba(0, 0, 0, 0.07);
$blue: #0a84ff;

.rs-body {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 20px;
  align-items: start;
}

.rs-label {
  display: block;
  margin-bottom: 10px;
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.14em;
  text-transform: uppercase;
  color: $faint;
}

.rs-preview-col {
  min-width: 0;
}

.rs-origin-target {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 12px 0 0;
  font-size: 11.5px;
  color: $muted;
  word-break: break-all;
}

.rs-target-col {
  min-width: 0;
  padding-left: 20px;
  border-left: 1px solid $line;
}

.rs-seg {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.rs-seg-item {
  appearance: none;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 14px;
  border-radius: 999px;
  border: 1px solid rgba(0, 0, 0, 0.09);
  background: rgba(255, 255, 255, 0.7);
  font-family: inherit;
  font-size: 12.5px;
  color: #3a3a3c;
  cursor: pointer;
  transition: all 0.16s ease;

  &:hover {
    border-color: $blue;
  }

  &.is-active {
    border-color: $blue;
    color: $ink;
    font-weight: 600;
    background: rgba(255, 255, 255, 0.96);
    box-shadow:
      0 0 0 3px rgba(10, 132, 255, 0.08),
      0 4px 14px rgba(12, 18, 38, 0.08);
  }
}

.rs-form {
  margin-top: 12px;
}

.rs-form-item {
  margin-bottom: 0;
}

.rs-scope-tip {
  margin: 10px 0 0;
  font-size: 11.5px;
  line-height: 1.6;
  color: $muted;
}

.rs-note {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin: 14px 0 0;
  padding: 9px 11px;
  border-radius: 10px;
  font-size: 11px;
  line-height: 1.6;
  color: #6e6e73;
  background: rgba(10, 132, 255, 0.05);
  border: 1px dashed rgba(10, 132, 255, 0.18);

  i {
    margin-top: 2px;
    color: $blue;
  }
}

.rs-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

@include respond-to(phone) {
  .rs-body {
    grid-template-columns: minmax(0, 1fr);
    gap: 16px;
  }

  .rs-target-col {
    padding-left: 0;
    padding-top: 16px;
    border-left: none;
    border-top: 1px solid $line;
  }
}
</style>

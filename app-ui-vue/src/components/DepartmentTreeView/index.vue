<template>
  <div class="dept-view">
    <!-- 部门命令栏：单行搜索 + 筛选 + 新增 -->
    <div class="dept-command-bar">
      <div class="dept-command-search">
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="8" /><line x1="21" y1="21" x2="16.65" y2="16.65" /></svg>
        <input
          v-model="searchForm.likeName"
          type="text"
          :placeholder="$t('department.searchPlaceholder')"
          @input="onSearchInput"
          @keyup.enter="handleSearch"
        >
      </div>
      <input
        v-model="searchForm.equalsDepartmentCode"
        type="text"
        class="dept-command-field"
        :placeholder="$t('department.code')"
        @input="onSearchInput"
        @keyup.enter="handleSearch"
      >
      <el-select
        v-model="searchForm.flagEquals"
        class="dept-command-status"
        :placeholder="$t('department.status')"
        clearable
        multiple
        collapse-tags
        @change="handleSearch"
      >
        <el-option
          v-for="item in statusOptions"
          :key="item.code"
          :label="item.label"
          :value="item.code"
        />
      </el-select>
      <button class="dept-command-reset" @click="handleReset">{{ $t('common.reset') }}</button>
      <button class="dept-btn-primary dept-btn-sm dept-command-add" @click="handleAdd">
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round"><line x1="12" y1="5" x2="12" y2="19" /><line x1="5" y1="12" x2="19" y2="12" /></svg>
        {{ $t('department.addDepartment') }}
      </button>
    </div>

    <!-- 分栏布局 -->
    <div class="dept-split">
      <!-- 左侧面板：树 -->
      <div class="dept-left">
        <!-- 树形区域 -->
        <div class="dept-tree-wrap">
          <div v-loading="loading" class="dept-tree-inner">
            <el-tree
              ref="departmentTree"
              :data="treeData"
              :props="treeProps"
              node-key="id"
              lazy
              :load="loadNode"
              @node-click="handleNodeClick"
            >
              <span slot-scope="{ node, data }" class="tree-row">
                <span class="tree-row-main">
                  <el-tooltip class="item" placement="right" effect="light" popper-class="dept-tooltip">
                    <span class="tree-name">{{ data.departmentName }}</span>
                    <template slot="content">
                      <div class="detail-card">
                        <div class="detail-head">
                          <span class="detail-head-icon">
                            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" /></svg>
                          </span>
                          部门详情
                        </div>
                        <div class="detail-body">
                          <div class="detail-row">
                            <span class="detail-label">名称</span>
                            <span class="detail-val">{{ data.departmentName }}</span>
                          </div>
                          <div class="detail-row">
                            <span class="detail-label">编码</span>
                            <span class="detail-val">{{ data.departmentCode || '—' }}</span>
                          </div>
                          <div class="detail-row">
                            <span class="detail-label">负责人</span>
                            <span class="detail-val">{{ data.manager || '—' }}</span>
                          </div>
                          <div class="detail-row">
                            <span class="detail-label">状态</span>
                            <span class="detail-val">
                              <span class="status-dot" :class="'dot-' + data.flag" />
                              {{ getDepartmentStatusLabel(data.flag) }}
                            </span>
                          </div>
                          <div class="detail-row">
                            <span class="detail-label">添加时间</span>
                            <span class="detail-val">{{ data.createTime | formatDate }}</span>
                          </div>
                          <div class="detail-row">
                            <span class="detail-label">更新时间</span>
                            <span class="detail-val">{{ data.updateTime | formatDate }}</span>
                          </div>
                          <div class="detail-row detail-row-full">
                            <span class="detail-label">描述</span>
                            <span class="detail-val">{{ data.description || '—' }}</span>
                          </div>
                        </div>
                      </div>
                    </template>
                  </el-tooltip>
                  <span v-if="data.childrenCount && data.childrenCount > 0" class="dept-count">{{ data.childrenCount }}</span>
                </span>
                <span class="tree-row-actions">
                  <button class="action-btn action-edit" title="编辑" @click="handleEdit(data)">
                    <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M11 4H4a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2v-7" /><path d="M18.5 2.5a2.121 2.121 0 0 1 3 3L12 15l-4 1 1-4 9.5-9.5z" /></svg>
                    <span>编辑</span>
                  </button>
                  <el-dropdown size="small" trigger="click" @command="handleMoreActions">
                    <button class="action-btn action-more" title="更多">
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="12" cy="12" r="1" /><circle cx="19" cy="12" r="1" /><circle cx="5" cy="12" r="1" /></svg>
                    </button>
                    <el-dropdown-menu slot="dropdown">
                      <el-dropdown-item :command="{type: 'move', row: data}" icon="el-icon-sort">
                        移动到其他部门
                      </el-dropdown-item>
                      <el-dropdown-item :command="{type: 'delete', row: data}" divided icon="el-icon-delete">
                        删除
                      </el-dropdown-item>
                    </el-dropdown-menu>
                  </el-dropdown>
                </span>
              </span>
            </el-tree>

            <div v-if="!loading && (!treeData || treeData.length === 0)" class="dept-empty">
              <svg width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.2" stroke-linecap="round" opacity="0.3"><path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z" /></svg>
              <p>暂无部门数据</p>
            </div>
          </div>
        </div>

        <!-- 分页 -->
        <div class="dept-pagination">
          <el-pagination
            :current-page="currentPage"
            :page-sizes="[10, 20, 50, 100]"
            :page-size="pageSize"
            :total="total"
            layout="total, sizes, prev, pager, next, jumper"
            @size-change="handleSizeChange"
            @current-change="handlePageChange"
          />
        </div>
      </div>

      <!-- 右侧面板：人员归属工作台 -->
      <div class="dept-right">
        <div v-if="!selectedDepartment" class="emp-placeholder">
          <div class="emp-placeholder-inner">
            <svg width="56" height="56" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1" stroke-linecap="round" opacity="0.2"><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" /><circle cx="9" cy="7" r="4" /><path d="M23 21v-2a4 4 0 0 0-3-3.87" /><path d="M16 3.13a4 4 0 0 1 0 7.75" /></svg>
            <p class="emp-placeholder-title">{{ $t('department.membership.selectDept') }}</p>
            <p class="emp-placeholder-desc">{{ $t('department.membership.selectDeptHint') }}</p>
          </div>
        </div>

        <template v-else>
          <!-- 归属路径：公司 / 部门，明确当前操作对象 -->
          <div class="mbr-context">
            <div class="mbr-breadcrumb">
              <span class="mbr-crumb-company">{{ companyName }}</span>
              <span class="mbr-crumb-sep">/</span>
              <span class="mbr-crumb-dept">{{ selectedDepartment.departmentName }}</span>
            </div>
            <div class="mbr-context-actions">
              <span class="mbr-total">{{ $t('department.membership.memberCount', { count: employees.length }) }}</span>
              <el-tooltip :content="$t('common.refresh')" placement="bottom">
                <el-button
                  class="mbr-refresh"
                  size="mini"
                  icon="el-icon-refresh"
                  circle
                  :loading="employeesLoading || candidatesLoading"
                  @click="refreshWorkspace"
                />
              </el-tooltip>
            </div>
          </div>

          <!-- 归属规则 -->
          <div class="mbr-rules">
            <button class="mbr-rules-toggle" @click="rulesExpanded = !rulesExpanded">
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="12" cy="12" r="10" /><line x1="12" y1="16" x2="12" y2="12" /><line x1="12" y1="8" x2="12.01" y2="8" /></svg>
              <span>{{ $t('department.membership.rulesTitle') }}</span>
              <i :class="rulesExpanded ? 'el-icon-arrow-up' : 'el-icon-arrow-down'" />
            </button>
            <div v-show="rulesExpanded" class="mbr-rules-body">
              <span><b>01</b>{{ $t('department.membership.ruleMulti') }}</span>
              <span><b>02</b>{{ $t('department.membership.ruleScope') }}</span>
              <span><b>03</b>{{ $t('department.membership.ruleCurrent') }}</span>
            </div>
          </div>

          <!-- 双栏归属操作区 -->
          <div class="mbr-transfer">
            <section class="mbr-pane is-assigned">
              <header class="mbr-pane-head">
                <div class="mbr-pane-id">
                  <span class="mbr-dot dot-assigned" />
                  <span class="mbr-pane-title">{{ $t('department.membership.assignedTitle') }}</span>
                  <span class="mbr-pane-count">{{ filteredEmployees.length }}</span>
                </div>
                <div class="mbr-pane-search">
                  <i class="el-icon-search" />
                  <input
                    v-model="assignedKeyword"
                    type="text"
                    class="mbr-search-input"
                    :placeholder="$t('department.membership.searchAssigned')"
                  >
                  <i v-if="assignedKeyword" class="el-icon-close mbr-search-clear" @click="assignedKeyword = ''" />
                </div>
              </header>

              <div v-loading="employeesLoading" class="mbr-pane-scroll">
                <div v-if="!employeesLoading && filteredEmployees.length === 0" class="mbr-empty">
                  <div class="mbr-empty-glyph"><i :class="assignedKeyword ? 'el-icon-search' : 'el-icon-user'" /></div>
                  <p>{{ assignedKeyword ? $t('department.membership.noAssignedSearch') : $t('department.membership.noAssigned') }}</p>
                </div>
                <div v-else class="mbr-member-list">
                  <el-checkbox
                    v-for="emp in filteredEmployees"
                    :key="emp.id"
                    v-model="pickedEmployeeIds"
                    :label="emp.id"
                    class="mbr-member is-assigned"
                  >
                    <span class="mbr-member-inner">
                      <span class="mbr-avatar">{{ formatInitial(emp) }}</span>
                      <span class="mbr-info">
                        <span class="mbr-name">{{ displayName(emp) }}</span>
                        <span class="mbr-account">@{{ emp.userName }}</span>
                      </span>
                      <span class="mbr-status" :class="emp.flag === 1 ? 'is-active' : 'is-disabled'">
                        {{ emp.flag === 1 ? $t('department.membership.active') : $t('department.membership.disabled') }}
                      </span>
                    </span>
                  </el-checkbox>
                </div>
              </div>
              <footer class="mbr-pane-foot">
                <el-button
                  type="text"
                  size="mini"
                  class="mbr-link"
                  :disabled="!filteredEmployees.length"
                  @click="toggleSelectAllAssigned"
                >
                  {{ allAssignedSelected ? $t('department.membership.cancelSelectAll') : $t('department.membership.selectAll') }}
                </el-button>
                <el-button
                  size="mini"
                  type="danger"
                  plain
                  :disabled="!pickedEmployeeIds.length"
                  :loading="batchRemoving"
                  @click="handleBatchRemove"
                >
                  {{ $t('department.membership.batchRemove', { count: pickedEmployeeIds.length }) }}
                </el-button>
              </footer>
            </section>
            <div class="mbr-bridge" aria-hidden="true">
              <span class="mbr-bridge-line" />
              <span class="mbr-bridge-symbol">⇄</span>
              <span class="mbr-bridge-line" />
            </div>

            <section class="mbr-pane is-available">
              <header class="mbr-pane-head">
                <div class="mbr-pane-id">
                  <span class="mbr-dot dot-available" />
                  <span class="mbr-pane-title">{{ $t('department.membership.availableTitle') }}</span>
                  <span class="mbr-pane-count">{{ candidateTotal }}</span>
                </div>
                <div class="mbr-filter-row">
                  <el-select
                    v-model="userSearchField"
                    size="mini"
                    class="mbr-field-select"
                    @change="onUserSearchFieldChange"
                  >
                    <el-option :label="$t('department.membership.searchByNick')" value="nickNameLike" />
                    <el-option :label="$t('department.membership.searchByUser')" value="userNameLike" />
                  </el-select>
                  <div class="mbr-pane-search">
                    <i class="el-icon-search" />
                    <input
                      v-model="userSearchQuery"
                      type="text"
                      class="mbr-search-input"
                      :placeholder="$t('department.membership.searchAvailable')"
                      @input="onUserSearchInput"
                      @keyup.enter="loadCandidates"
                    >
                    <i v-if="userSearchQuery" class="el-icon-close mbr-search-clear" @click="clearUserSearch" />
                  </div>
                </div>
              </header>
              <div v-loading="candidatesLoading" class="mbr-pane-scroll">
                <div v-if="candidateError" class="mbr-error">
                  <i class="el-icon-warning-outline" />
                  <p>{{ $t('department.membership.loadFailed') }}</p>
                  <el-button size="mini" type="primary" plain @click="loadCandidates">
                    {{ $t('department.membership.retry') }}
                  </el-button>
                </div>
                <div v-else-if="!candidatesLoading && candidates.length === 0" class="mbr-empty">
                  <div class="mbr-empty-glyph"><i :class="userSearchQuery ? 'el-icon-search' : 'el-icon-user'" /></div>
                  <p>{{ userSearchQuery ? $t('department.membership.noCandidatesSearch') : $t('department.membership.noCandidates') }}</p>
                </div>
                <div v-else class="mbr-member-list">
                  <el-checkbox
                    v-for="user in candidates"
                    :key="user.id"
                    v-model="pickedUserIds"
                    :label="user.id"
                    :disabled="isDepartmentMember(user)"
                    class="mbr-member is-available"
                    :class="{ 'is-already-member': isDepartmentMember(user) }"
                  >
                    <span class="mbr-member-inner">
                      <span class="mbr-avatar">{{ formatInitial(user) }}</span>
                      <span class="mbr-info">
                        <span class="mbr-name">{{ displayName(user) }}</span>
                        <span class="mbr-account">@{{ user.userName }}</span>
                      </span>
                      <span v-if="isDepartmentMember(user)" class="mbr-already">
                        {{ $t('department.membership.alreadyMember') }}
                      </span>
                    </span>
                  </el-checkbox>
                </div>
              </div>
              <footer class="mbr-pane-foot mbr-pane-foot-available">
                <el-pagination
                  class="mbr-pagination"
                  small
                  layout="prev, pager, next"
                  :current-page="candidatePage"
                  :page-size="candidatePageSize"
                  :total="candidateTotal"
                  @current-change="handleCandidatePageChange"
                />
                <div class="mbr-add-actions">
                  <el-button
                    type="text"
                    size="mini"
                    class="mbr-link"
                    :disabled="!selectableCandidateIds.length"
                    @click="toggleSelectAllCandidates"
                  >
                    {{ allCandidatesSelected ? $t('department.membership.cancelSelectAll') : $t('department.membership.selectAll') }}
                  </el-button>
                  <el-button
                    size="mini"
                    type="primary"
                    :disabled="!pickedUserIds.length"
                    :loading="batchAdding"
                    @click="handleBatchAdd"
                  >
                    {{ $t('department.membership.confirmAdd', { count: pickedUserIds.length }) }}
                  </el-button>
                </div>
              </footer>
            </section>
          </div>
        </template>
      </div>
    </div>

    <!-- 部门编辑对话框 -->
    <el-dialog
      :title="dialogTitle"
      :visible.sync="dialogVisible"
      width="520px"
      :modal="true"
      :before-close="handleDialogClose"
      append-to-body
      class="dept-dialog"
    >
      <el-form ref="editForm" :model="editForm" :rules="formRules" label-width="90px" class="dept-form">
        <el-form-item label="部门名称" prop="departmentName">
          <el-input v-model="editForm.departmentName" placeholder="请输入部门名称" size="medium" />
        </el-form-item>
        <el-form-item label="部门编码" prop="departmentCode">
          <el-input v-model="editForm.departmentCode" placeholder="请输入部门编码" size="medium" />
        </el-form-item>
        <el-form-item label="负责人" prop="manager">
          <el-input v-model="editForm.manager" placeholder="请输入负责人" size="medium" />
        </el-form-item>
        <el-form-item label="描述" prop="description">
          <el-input
            v-model="editForm.description"
            type="textarea"
            placeholder="请输入描述"
            :rows="3"
            resize="none"
          />
        </el-form-item>
        <el-form-item label="状态" prop="flag">
          <el-select v-model="editForm.flag" placeholder="请选择状态" size="medium" style="width: 100%">
            <el-option
              v-for="item in statusOptions"
              :key="item.code"
              :label="item.label"
              :value="item.code"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <div slot="footer" class="dept-dialog-footer">
        <button class="dept-btn-ghost" @click="handleDialogClose">取消</button>
        <button class="dept-btn-primary" :disabled="dialogSaving" @click="handleDialogConfirm">
          <span v-if="dialogSaving" class="btn-spinner" />
          {{ dialogSaving ? '保存中...' : '确认' }}
        </button>
      </div>
    </el-dialog>

    <!-- 移动部门对话框 -->
    <el-dialog
      title="移动部门"
      :visible.sync="moveDepartmentDialogVisible"
      width="480px"
      :modal="true"
      :before-close="handleMoveDepartmentDialogClose"
      append-to-body
      class="dept-dialog"
    >
      <el-form ref="moveDepartmentForm" :model="moveDepartmentForm" label-width="90px" class="dept-form">
        <el-form-item label="目标父部门">
          <div class="move-hint">
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="12" cy="12" r="10" /><line x1="12" y1="16" x2="12" y2="12" /><line x1="12" y1="8" x2="12.01" y2="8" /></svg>
            <span>支持模糊搜索；不能选择自身作为目标</span>
          </div>
          <el-select
            v-model="moveDepartmentForm.targetParentId"
            filterable
            remote
            clearable
            placeholder="请输入部门名称搜索"
            :remote-method="remoteSearchParents"
            :loading="parentRemoteLoading"
            style="width:100%; margin-top: 8px;"
            :popper-class="'parent-select-popper'"
            @change="onParentSelect"
          >
            <el-option
              v-for="item in parentCandidates"
              :key="item.id"
              :label="item.departmentName + (item.departmentCode ? ' — ' + item.departmentCode : '')"
              :value="item.id"
            />
            <el-option
              v-if="!parentCandidates.length && !parentRemoteLoading"
              :key="'no-result'"
              :label="'无匹配结果'"
              :value="null"
              disabled
            />
          </el-select>
        </el-form-item>
      </el-form>
      <div slot="footer" class="dept-dialog-footer">
        <button class="dept-btn-ghost" @click="handleMoveDepartmentDialogClose">取消</button>
        <button class="dept-btn-primary" :disabled="moveSaving" @click="handleMoveDepartmentConfirm">
          <span v-if="moveSaving" class="btn-spinner" />
          {{ moveSaving ? '移动中...' : '确认移动' }}
        </button>
      </div>
    </el-dialog>

  </div>
</template>

<script>
import {
  adminQueryDepartment,
  applyUserToDepartment,
  deleteDepartment,
  getDepartmentEmployees,
  listChildren,
  moveDepartmentTo,
  removeUserFromDepartment,
  saveDepartment
} from '@/api/department'
import {adminQueryUser} from '@/api/admin_user'
import {runBatchWithLimit} from '@/utils/batch-request'

export default {
  name: 'DepartmentTreeView',
  filters: {
    formatDate(date) {
      if (!date) return ''
      const d = new Date(date)
      return `${d.getFullYear()}-${(d.getMonth() + 1).toString().padStart(2, '0')}-${d.getDate().toString().padStart(2, '0')} ${d.getHours().toString().padStart(2, '0')}:${d.getMinutes().toString().padStart(2, '0')}:${d.getSeconds().toString().padStart(2, '0')}`
    }
  },
  props: {
    companyId: {
      type: Number,
      required: true
    },
    companyName: {
      type: String,
      default: ''
    },
    compact: {
      type: Boolean,
      default: false
    }
  },
  data() {
    return {
      loading: false,
      dialogSaving: false,
      moveSaving: false,
      searchDebounceTimer: null,
      // 人员归属工作台
      selectedDepartment: null,
      rulesExpanded: true,
      employees: [],
      employeesLoading: false,
      assignedKeyword: '',
      pickedEmployeeIds: [],
      batchRemoving: false,
      candidates: [],
      candidateTotal: 0,
      candidatePage: 1,
      candidatePageSize: 10,
      candidatesLoading: false,
      candidateError: false,
      userSearchField: 'nickNameLike',
      userSearchQuery: '',
      userSearchDebounceTimer: null,
      pickedUserIds: [],
      batchAdding: false,
      searchForm: {
        likeName: '',
        equalsDepartmentCode: '',
        flagEquals: [],
        equalsCompanyId: null
      },
      sortParams: {},
      currentPage: 1,
      pageSize: 10,
      total: 0,
      treeData: [],
      dialogVisible: false,
      moveDepartmentDialogVisible: false,
      dialogType: 'add',
      editForm: {
        id: undefined,
        departmentName: '',
        departmentCode: '',
        companyId: null,
        manager: '',
        description: '',
        flag: 1,
        parentId: undefined
      },
      moveDepartmentForm: {
        departmentId: undefined,
        targetParentId: undefined
      },
      parentCandidates: [],
      parentRemoteLoading: false,
      parentRemoteSize: 50,
      parentRemoteLastQuery: '',
      formRules: {
        departmentName: [
          { required: true, message: '请输入部门名称', trigger: 'blur' }
        ],
        flag: [
          { required: true, message: '请选择状态', trigger: 'change' }
        ]
      },
      statusOptions: [
        { code: 1, label: '已激活' },
        { code: 2, label: '禁用' }
      ],
      treeProps: {
        label: 'departmentName',
        children: 'children',
        isLeaf: 'isLeaf'
      }
    }
  },
  computed: {
    dialogTitle() {
      return this.dialogType === 'add' ? '新增部门' : '编辑部门'
    },
    filteredEmployees() {
      const keyword = this.assignedKeyword.trim().toLowerCase()
      if (!keyword) return this.employees
      return this.employees.filter(user => this.matchKeyword(user, keyword))
    },
    allAssignedSelected() {
      return this.filteredEmployees.length > 0 && this.filteredEmployees.every(emp => this.pickedEmployeeIds.includes(emp.id))
    },
    selectableCandidateIds() {
      const memberIds = this.employees.map(emp => emp.id)
      return this.candidates.filter(user => !memberIds.includes(user.id)).map(user => user.id)
    },
    allCandidatesSelected() {
      return this.selectableCandidateIds.length > 0 && this.selectableCandidateIds.every(id => this.pickedUserIds.includes(id))
    }
  },
  watch: {
    companyId: {
      immediate: true,
      handler(newVal) {
        if (newVal) {
          this.searchForm.equalsCompanyId = newVal
          this.editForm.companyId = newVal
          this.loadDepartmentData()
        }
      }
    }
  },
  beforeDestroy() {
    clearTimeout(this.searchDebounceTimer)
    clearTimeout(this.userSearchDebounceTimer)
  },
  methods: {
    escapeHtml(str = '') {
      return String(str).replace(/[&<>"'\/]/g, function(s) {
        const entityMap = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;', '/': '&#x2F;' }
        return entityMap[s]
      })
    },
    highlight(text = '') {
      const keyword = (this.searchForm.likeName || '').trim()
      if (!keyword) return this.escapeHtml(text)
      const safe = this.escapeHtml(text)
      const re = new RegExp(`(${keyword.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')})`, 'ig')
      return safe.replace(re, '<mark>$1</mark>')
    },

    onSearchInput() {
      clearTimeout(this.searchDebounceTimer)
      this.searchDebounceTimer = setTimeout(() => {
        this.currentPage = 1
        this.handleSearch()
      }, 450)
    },

    async loadDepartmentData() {
      this.loading = true
      try {
        const params = {
          ...this.searchForm,
          ...this.sortParams,
          treeRootFlag: 1
        }
        const response = await adminQueryDepartment(params, this.currentPage, this.pageSize)
        const resData = response.data || {}
        const list = (resData.data && Array.isArray(resData.data)) ? resData.data : (resData.list || [])
        this.total = resData.total != null ? resData.total : list.length

        const treeData = []
        for (const department of list) {
          const departmentWithChildren = {
            ...department,
            isLeaf: !(department.childrenCount && department.childrenCount > 0)
          }
          treeData.push(departmentWithChildren)
        }
        this.treeData = treeData
      } catch (error) {
        console.error('加载部门数据失败:', error)
        // 消息提示由后端统一控制
      } finally {
        this.loading = false
      }
    },

    async loadNode(node, resolve) {
      if (node.level === 0) {
        resolve(this.treeData)
        return
      }

      try {
        const response = await listChildren(node.data.id)
        const children = response.data || []
        const childrenWithIsLeaf = []
        for (const child of children) {
          childrenWithIsLeaf.push({
            ...child,
            isLeaf: !(child.childrenCount && child.childrenCount > 0)
          })
        }
        resolve(childrenWithIsLeaf)
      } catch (error) {
        console.error(`加载部门 ${node.data.id} 的子节点失败:`, error)
        resolve([])
      }
    },

    handleSearch() {
      this.currentPage = 1
      this.loadDepartmentData()
    },

    handleReset() {
      this.searchForm = {
        likeName: '',
        equalsDepartmentCode: '',
        flagEquals: [],
        equalsCompanyId: this.companyId,
        treeRootFlag: 1
      }
      this.sortParams = {}
      this.currentPage = 1
      this.pageSize = 10
      this.loadDepartmentData()
    },

    handleAdd() {
      this.dialogType = 'add'
      this.editForm = {
        id: undefined,
        departmentName: '',
        departmentCode: '',
        companyId: this.companyId,
        manager: '',
        description: '',
        flag: 1,
        parentId: undefined
      }
      this.dialogVisible = true
    },

    handleAddChild(row) {
      this.dialogType = 'add'
      this.editForm = {
        id: undefined,
        departmentName: '',
        departmentCode: '',
        companyId: this.companyId,
        manager: '',
        description: '',
        flag: 1,
        parentId: row && row.id ? row.id : undefined
      }
      this.dialogVisible = true
    },

    async handleMoveDepartment(row) {
      this.moveDepartmentForm.departmentId = row.id
      this.moveDepartmentForm.targetParentId = undefined
      this.parentCandidates = []
      this.parentRemoteLastQuery = ''
      this.moveDepartmentDialogVisible = true
      this.remoteSearchParents('')
    },

    handleEdit(row) {
      this.dialogType = 'edit'
      this.editForm = { ...row }
      this.dialogVisible = true
    },

    handleDelete(row) {
      this.$confirm(`确定要删除部门 "${row.departmentName}" 吗？`, '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(async() => {
        try {
          await deleteDepartment(row.id)
          // 消息提示由后端统一控制
          this.loadDepartmentData()
        } catch (error) {
          console.error('删除失败:', error)
        }
      })
    },

    getDepartmentStatusTagType(flag) {
      switch (flag) {
        case 1:
          return 'success'
        case 2:
          return 'warning'
        default:
          return 'info'
      }
    },

    getDepartmentStatusLabel(flag) {
      const status = this.statusOptions.find(item => item.code === flag)
      return status ? status.label : '未知状态'
    },

    handleDialogClose() {
      this.dialogVisible = false
      if (this.$refs.editForm && this.$refs.editForm.resetFields) {
        this.$refs.editForm.resetFields()
      }
    },

    async handleDialogConfirm() {
      this.$refs.editForm.validate(async(valid) => {
        if (valid) {
          this.dialogSaving = true
          try {
            if (this.dialogType === 'add' && this.editForm.parentId) {
              const saveResponse = await saveDepartment({
                departmentName: this.editForm.departmentName,
                departmentCode: this.editForm.departmentCode,
                companyId: this.companyId,
                manager: this.editForm.manager,
                description: this.editForm.description,
                flag: this.editForm.flag
              })
              if (saveResponse.data && saveResponse.data.id) {
                await moveDepartmentTo(this.editForm.parentId, saveResponse.data.id)
                // 消息提示由后端统一控制
              }
            } else {
              await saveDepartment(this.editForm)
              // 消息提示由后端统一控制
            }
            this.dialogVisible = false
            this.loadDepartmentData()
          } catch (error) {
            console.error('保存失败:', error)
            // 消息提示由后端统一控制
          } finally {
            this.dialogSaving = false
          }
        }
      })
    },

    handleMoreActions(command) {
      switch (command.type) {
        case 'addChild':
          this.handleAddChild(command.row)
          break
        case 'move':
          this.handleMoveDepartment(command.row)
          break
        case 'delete':
          this.handleDelete(command.row)
          break
      }
    },

    handleMoveDepartmentDialogClose() {
      this.moveDepartmentDialogVisible = false
      this.moveDepartmentForm.targetParentId = undefined
      this.parentCandidates = []
      this.parentRemoteLoading = false
      this.parentRemoteLastQuery = ''
      if (this.$refs.moveDepartmentForm && this.$refs.moveDepartmentForm.resetFields) {
        this.$refs.moveDepartmentForm.resetFields()
      }
    },

    onParentSelect(selectedId) {
      if (!selectedId) return
      if (selectedId === this.moveDepartmentForm.departmentId) {
        // 消息提示由后端统一控制
        this.moveDepartmentForm.targetParentId = undefined
      }
    },

    async remoteSearchParents(query) {
      if (query === this.parentRemoteLastQuery) return
      this.parentRemoteLastQuery = query
      this.parentRemoteLoading = true
      try {
        const params = {
          likeName: query || undefined,
          equalsDepartmentCode: undefined,
          equalsCompanyId: this.companyId,
          pageNum: 1,
          pageSize: this.parentRemoteSize
        }
        const response = await adminQueryDepartment(params)
        const resData = response.data || {}
        const list = (resData.data && Array.isArray(resData.data)) ? resData.data : (resData.list || [])
        this.parentCandidates = list.filter(item => item.id !== this.moveDepartmentForm.departmentId)
      } catch (error) {
        console.error('搜索父部门失败:', error)
        this.parentCandidates = []
      } finally {
        this.parentRemoteLoading = false
      }
    },

    async handleMoveDepartmentConfirm() {
      if (!this.moveDepartmentForm.targetParentId) {
        // 消息提示由后端统一控制
        return
      }
      if (this.moveDepartmentForm.targetParentId === this.moveDepartmentForm.departmentId) {
        // 消息提示由后端统一控制
        return
      }
      this.moveSaving = true
      try {
        await moveDepartmentTo(this.moveDepartmentForm.targetParentId, this.moveDepartmentForm.departmentId)
        // 消息提示由后端统一控制
        this.handleMoveDepartmentDialogClose()
        this.loadDepartmentData()
      } catch (error) {
        console.error('移动部门失败:', error)
      } finally {
        this.moveSaving = false
      }
    },

    // ==================== 人员归属 ====================

    handleNodeClick(data) {
      if (this.selectedDepartment && this.selectedDepartment.id === data.id) return
      this.selectedDepartment = data
      this.assignedKeyword = ''
      this.userSearchQuery = ''
      this.pickedEmployeeIds = []
      this.pickedUserIds = []
      this.candidatePage = 1
      this.candidateError = false
      this.loadEmployees(data.id)
      this.loadCandidates()
    },

    async loadEmployees(departmentId) {
      this.employeesLoading = true
      this.employees = []
      this.pickedEmployeeIds = []
      try {
        const response = await getDepartmentEmployees(departmentId)
        this.employees = response.data || []
      } catch (error) {
        this.employees = []
      } finally {
        this.employeesLoading = false
      }
    },

    async loadCandidates() {
      if (!this.selectedDepartment) return
      this.candidatesLoading = true
      this.candidateError = false
      this.pickedUserIds = []
      try {
        const keyword = this.userSearchQuery.trim()
        const params = keyword ? { [this.userSearchField]: keyword } : {}
        const response = await adminQueryUser(params, this.candidatePage, this.candidatePageSize)
        const resData = response.data || {}
        this.candidates = Array.isArray(resData.data) ? resData.data : (resData.list || [])
        this.candidateTotal = resData.total != null ? resData.total : this.candidates.length
      } catch (error) {
        this.candidates = []
        this.candidateTotal = 0
        this.candidateError = true
      } finally {
        this.candidatesLoading = false
      }
    },

    onUserSearchInput() {
      clearTimeout(this.userSearchDebounceTimer)
      this.userSearchDebounceTimer = setTimeout(() => {
        this.candidatePage = 1
        this.loadCandidates()
      }, 350)
    },

    onUserSearchFieldChange() {
      this.candidatePage = 1
      this.loadCandidates()
    },

    clearUserSearch() {
      this.userSearchQuery = ''
      this.candidatePage = 1
      this.loadCandidates()
    },

    handleCandidatePageChange(page) {
      this.candidatePage = page
      this.loadCandidates()
    },

    refreshWorkspace() {
      if (!this.selectedDepartment) return
      this.loadEmployees(this.selectedDepartment.id)
      this.loadCandidates()
    },

    isDepartmentMember(user) {
      return this.employees.some(emp => emp.id === user.id)
    },

    displayName(user) {
      return user.nickName || user.userName
    },

    formatInitial(user) {
      return String(this.displayName(user) || '?').charAt(0).toUpperCase()
    },

    matchKeyword(user, keyword) {
      return [user.userName, user.nickName]
        .filter(Boolean)
        .some(field => String(field).toLowerCase().includes(keyword))
    },

    toggleSelectAllAssigned() {
      const ids = this.filteredEmployees.map(emp => emp.id)
      this.pickedEmployeeIds = this.allAssignedSelected ? [] : ids
    },

    toggleSelectAllCandidates() {
      const ids = this.selectableCandidateIds
      this.pickedUserIds = this.allCandidatesSelected ? [] : [...ids]
    },

    async handleBatchAdd() {
      if (!this.selectedDepartment || this.pickedUserIds.length === 0) return
      const ids = [...this.pickedUserIds]
      const departmentId = this.selectedDepartment.id
      this.batchAdding = true
      try {
        const results = await runBatchWithLimit(ids, id => applyUserToDepartment(id, departmentId))
        const success = results.filter(result => result.ok).length
        const fail = results.length - success
        if (fail === 0) {
          this.$message.success(this.$t('department.membership.addSuccess', { count: success }))
        } else if (success === 0) {
          this.$message.error(this.$t('department.membership.addFailed', { fail }))
        } else {
          this.$message.warning(this.$t('department.membership.addPartial', { success, fail }))
        }
        this.pickedUserIds = []
        await Promise.all([this.loadEmployees(departmentId), this.loadCandidates()])
      } finally {
        this.batchAdding = false
      }
    },

    async handleBatchRemove() {
      if (!this.selectedDepartment || this.pickedEmployeeIds.length === 0) return
      const ids = [...this.pickedEmployeeIds]
      const departmentId = this.selectedDepartment.id
      try {
        await this.$confirm(
          this.$t('department.membership.removeConfirm', { count: ids.length, dept: this.selectedDepartment.departmentName }),
          this.$t('department.membership.removeConfirmTitle'),
          {
            confirmButtonText: this.$t('department.membership.removeConfirmBtn'),
            cancelButtonText: this.$t('common.cancel'),
            type: 'warning',
            confirmButtonClass: 'el-button--danger'
          }
        )
      } catch (error) {
        return
      }
      this.batchRemoving = true
      try {
        const results = await runBatchWithLimit(ids, id => removeUserFromDepartment(id, departmentId))
        const success = results.filter(result => result.ok).length
        const fail = results.length - success
        if (fail === 0) {
          this.$message.success(this.$t('department.membership.removeSuccess', { count: success }))
        } else if (success === 0) {
          this.$message.error(this.$t('department.membership.removeFailed', { fail }))
        } else {
          this.$message.warning(this.$t('department.membership.removePartial', { success, fail }))
        }
        this.pickedEmployeeIds = []
        await Promise.all([this.loadEmployees(departmentId), this.loadCandidates()])
      } finally {
        this.batchRemoving = false
      }
    },

    handlePageChange(page) {
      this.currentPage = page
      this.loadDepartmentData()
    },

    handleSizeChange(size) {
      this.pageSize = size
      this.currentPage = 1
      this.loadDepartmentData()
    }
  }
}
</script>

<style lang="scss" scoped>
@import './styles';
</style>

<style lang="scss">
.parent-select-popper .el-select-dropdown__item {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>

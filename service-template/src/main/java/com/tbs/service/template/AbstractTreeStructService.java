package com.tbs.service.template;

import com.tbs.common.error.AssertUtil;
import com.tbs.common.util.base.CollUtil;
import com.tbs.service.template.entity.IIdentifiable;
import com.tbs.struct.tree.api.persistence.ITreeStorable;
import com.tbs.struct.tree.api.persistence.ITreeStore;
import com.tbs.struct.tree.model.TreeNodeModel;

import java.util.List;

/**
 * 抽象树状结构服务
 *
 * @param <E> 树实体类型
 * @author abstergo
 */
public abstract class AbstractTreeStructService<E extends IIdentifiable<Long>> implements ITreeStructService<E> {

    /**
     * 获取树存储接口
     *
     * @return 树存储实例
     */
    protected abstract ITreeStore<Long> getTreeStore();

    /**
     * 获取树节点组名
     *
     * @return 树组名
     */
    protected abstract String getGroupName();

    /**
     * 根据实体ID查询实体
     *
     * @param id 实体ID
     * @return 实体对象
     */
    protected abstract E queryById(Long id);

    /**
     * 构建树节点ID
     *
     * @param d 实体ID
     * @param e 实体对象
     * @return 树节点ID
     */
    protected abstract String getNodeId(Long d, E e);

    /**
     * 重建树结构
     */
    public void rebuildTree() {
        getTreeStore().tryRebuildStructure(getGroupName());
    }

    /**
     * 获取树节点实体
     *
     * @param id 树节点id
     * @return 树节点实体
     */
    public ITreeStorable getTreeNode(Long id) {
        var s = getTreeStore().getNodeByEntityIdAndGroup(id, getGroupName());
        if (s != null) {
            return s;
        }
        return null;
    }

    @Override
    public List<ITreeStorable> getChildren(Long id) {
        var e = getTreeNode(id);
        if (e == null) {
            return List.of();
        }
        return getTreeStore().getDirectChildren(e.getNodeId(), e.getTreeGroup());
    }

    @Override
    public boolean deleteLeaf(Long id) {
        var e = getTreeNode(id);
        if (e == null) {
            return false;
        }
        var children = getTreeStore().getDirectChildren(e.getNodeId(), e.getTreeGroup());
        if (CollUtil.isNotEmpty(children)) {
            return false;
        }

        getTreeStore().delete(e.getNodeId(), e.getTreeGroup());

        return true;
    }

    @Override
    public void setToTree(Long id, Long p) {
        var ce = queryById(id);
        AssertUtil.isTrue(ce == null, "数据不存在");
        ITreeStorable parent = null;
        if (p != null) {
            var pe = queryById(p);
            AssertUtil.isTrue(pe == null, "数据不存在");
            parent = getTreeNode(p);
            /*
             * 如果父节点没有树信息，先创建父节点的树节点
             */
            if (parent == null) {
                parent = new TreeNodeModel(getNodeId(p, pe), getGroupName(), p);
                getTreeStore().store(parent, null);
            }
        }
        var group = parent == null ? getGroupName() : parent.getTreeGroup();
        var source = getTreeNode(id);
        if (source == null) {
            source = new TreeNodeModel(getNodeId(id, ce), group, id);
        }
        getTreeStore().store(source, parent == null ? null : parent.getNodeId());
    }

    @Override
    public boolean isLeaf(Long id) {
        var e = getTreeNode(id);
        var children = getTreeStore().getDirectChildren(e.getNodeId(), e.getTreeGroup());
        return CollUtil.isEmpty(children);
    }

    @Override
    public boolean isRoot(Long id) {
        var e = getTreeNode(id);
        var p = getTreeStore().getParentNodes(e.getNodeId(), e.getTreeGroup());
        return CollUtil.isNotEmpty(p);
    }

    @Override
    public ITreeStorable getNode(Long id) {
        return getTreeNode(id);
    }
}

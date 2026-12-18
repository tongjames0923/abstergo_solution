package com.tbs.service.template;

import com.tbs.service.template.entity.IIdentifiable;
import com.tbs.struct.tree.api.persistence.ITreeStorable;

import java.util.List;

/**
 * 树结构服务接口
 *
 * @param <E> 树实体类型
 * @author abstergo
 */
public interface ITreeStructService<E extends IIdentifiable<Long>> {

    /**
     * 根据ID获取树实体的直接子节点
     *
     * @param id 实体ID
     * @return 直接子节点列表
     */
    List<ITreeStorable> getChildren(Long id);

    /**
     * 根据ID获取树结构数据
     *
     * @param id 实体ID
     * @return 树节点
     */
    ITreeStorable getNode(Long id);

    /**
     * 删除叶子
     *
     * @param id 实体ID
     * @return 删除成功返回 true
     */
    boolean deleteLeaf(Long id);

    /**
     * 判断是否是叶子
     *
     * @param id 实体ID
     * @return 是叶子返回 true
     */
    boolean isLeaf(Long id);

    /**
     * 判断是否是根
     *
     * @param id 实体ID
     * @return 是根节点返回 true
     */
    boolean isRoot(Long id);

    /**
     * 设置为树，若parent为空则设置为根树
     *
     * @param data   实体ID
     * @param parent 父实体ID
     */
    void setToTree(Long data, Long parent);
}

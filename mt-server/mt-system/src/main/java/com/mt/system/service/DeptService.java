package com.mt.system.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.mybatis.LogicalDeleteHelper;
import com.mt.framework.tenant.TenantContext;
import com.mt.system.dto.DeptDtos;
import com.mt.system.entity.SysDept;
import com.mt.system.mapper.SysDeptMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 部门管理。
 *
 * @author shang
 */
@Slf4j
@Service
public class DeptService {

    private final SysDeptMapper deptMapper;
    private final com.mt.system.support.PlatformQuerySupport platformQuerySupport;

    public DeptService(SysDeptMapper deptMapper,
                       com.mt.system.support.PlatformQuerySupport platformQuerySupport) {
        this.deptMapper = deptMapper;
        this.platformQuerySupport = platformQuerySupport;
    }

    // ==================== F-18 部门树 ====================
    public List<DeptDtos.NodeResp> tree(String deptName, String status) {
        var wrapper = Wrappers.<SysDept>lambdaQuery().orderByAsc(SysDept::getOrderNum).orderByAsc(SysDept::getDeptId);
        if (status != null && !status.isBlank()) {
            wrapper.eq(SysDept::getStatus, status.trim());
        }
        List<SysDept> all = deptMapper.selectList(wrapper);

        Set<Long> visible = new HashSet<>();
        if (deptName != null && !deptName.isBlank()) {
            // 过滤时返回命中节点 + 其祖先链（保证树可展开）
            String keyword = deptName.trim();
            Map<Long, SysDept> byId = new HashMap<>();
            all.forEach(d -> byId.put(d.getDeptId(), d));
            for (SysDept dept : all) {
                if (dept.getDeptName() != null && dept.getDeptName().contains(keyword)) {
                    visible.add(dept.getDeptId());
                    String ancestors = dept.getAncestors();
                    if (ancestors != null && !ancestors.isBlank()) {
                        for (String part : ancestors.split(",")) {
                            if (!part.isBlank()) {
                                visible.add(Long.parseLong(part.trim()));
                            }
                        }
                    }
                }
            }
        } else {
            all.forEach(d -> visible.add(d.getDeptId()));
        }

        Map<Long, DeptDtos.NodeResp> nodeById = new HashMap<>();
        for (SysDept dept : all) {
            if (!visible.contains(dept.getDeptId())) {
                continue;
            }
            nodeById.put(dept.getDeptId(), DeptDtos.NodeResp.builder()
                    .deptId(dept.getDeptId())
                    .parentId(dept.getParentId())
                    .deptName(dept.getDeptName())
                    .orderNum(dept.getOrderNum())
                    .leader(dept.getLeader())
                    .phone(dept.getPhone())
                    .status(dept.getStatus())
                    .disabled(MtConstants.STATUS_DISABLED.equals(dept.getStatus()))
                    .children(new ArrayList<>())
                    .build());
        }
        List<DeptDtos.NodeResp> roots = new ArrayList<>();
        for (DeptDtos.NodeResp node : nodeById.values()) {
            Long parentId = node.getParentId();
            if (parentId == null || parentId == 0L || !nodeById.containsKey(parentId)) {
                roots.add(node);
            } else {
                nodeById.get(parentId).getChildren().add(node);
            }
        }
        sortRecursively(roots);
        return roots;
    }

    private void sortRecursively(List<DeptDtos.NodeResp> nodes) {
        nodes.sort(Comparator.comparing(n -> n.getOrderNum() == null ? 0 : n.getOrderNum()));
        for (DeptDtos.NodeResp node : nodes) {
            if (!node.getChildren().isEmpty()) {
                sortRecursively(node.getChildren());
            }
        }
    }

    // ==================== 详情（编辑回显） ====================
    public DeptDtos.DetailResp detail(long deptId) {
        SysDept dept = requireDept(deptId);
        return DeptDtos.DetailResp.builder()
                .deptId(dept.getDeptId())
                .parentId(dept.getParentId())
                .ancestors(dept.getAncestors())
                .deptName(dept.getDeptName())
                .orderNum(dept.getOrderNum())
                .leader(dept.getLeader())
                .phone(dept.getPhone())
                .email(dept.getEmail())
                .status(dept.getStatus())
                .createTime(dept.getCreateTime())
                .build();
    }

    // ==================== F-19 新增 ====================
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(DeptDtos.CreateReq req) {
        long parentId = req.parentId();
        String ancestors = resolveAncestors(parentId);
        ensureNameUnique(parentId, req.deptName().trim(), null);

        SysDept dept = new SysDept();
        dept.setParentId(parentId);
        dept.setAncestors(ancestors);
        dept.setDeptName(req.deptName().trim());
        dept.setOrderNum(req.orderNum());
        dept.setLeader(req.leader());
        dept.setPhone(req.phone());
        dept.setEmail(req.email());
        dept.setStatus(req.status() == null ? MtConstants.STATUS_NORMAL : req.status());
        deptMapper.insert(dept);

        Map<String, Object> data = new HashMap<>();
        data.put("deptId", dept.getDeptId());
        data.put("ancestors", dept.getAncestors());
        return data;
    }

    // ==================== F-19 编辑 ====================
    @Transactional(rollbackFor = Exception.class)
    public void update(DeptDtos.UpdateReq req) {
        if (req.deptId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "部门ID不能为空");
        }
        SysDept existing = requireDept(req.deptId());
        long parentId = req.parentId();
        if (parentId == existing.getDeptId()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "上级部门不能为自身");
        }
        String ancestors = resolveAncestors(parentId);
        // 防环：新父节点不能是自身子孙（用其 ancestors 是否包含自身判定）
        if (parentId != 0L) {
            SysDept parent = requireDept(parentId);
            String chain = "," + parent.getAncestors() + ",";
            if (chain.contains("," + existing.getDeptId() + ",")) {
                throw new BizException(ErrorCode.PARAM_INVALID, "上级部门不能为自身的下级部门");
            }
            ancestors = parent.getAncestors() + "," + parent.getDeptId();
        }
        ensureNameUnique(parentId, req.deptName().trim(), existing.getDeptId());

        SysDept update = new SysDept();
        update.setDeptId(existing.getDeptId());
        update.setParentId(parentId);
        update.setAncestors(ancestors);
        update.setDeptName(req.deptName().trim());
        update.setOrderNum(req.orderNum());
        update.setLeader(req.leader());
        update.setPhone(req.phone());
        update.setEmail(req.email());
        update.setStatus(req.status());
        deptMapper.updateById(update);

        // parentId 变更时重算全部子孙的 ancestors
        if (!java.util.Objects.equals(existing.getParentId(), parentId)
                || !java.util.Objects.equals(existing.getAncestors(), ancestors)) {
            update.setAncestors(ancestors);
            recomputeDescendants(update);
        }
    }

    private void recomputeDescendants(SysDept node) {
        List<SysDept> children = deptMapper.selectList(Wrappers.<SysDept>lambdaQuery()
                .eq(SysDept::getParentId, node.getDeptId()));
        long operatorId = TenantContext.requireUserId();
        for (SysDept child : children) {
            String ancestors = node.getAncestors() + "," + node.getDeptId();
            deptMapper.updateAncestors(child.getDeptId(), ancestors, operatorId);
            child.setAncestors(ancestors);
            recomputeDescendants(child);
        }
    }

    // ==================== F-20 删除 ====================
    @Transactional(rollbackFor = Exception.class)
    public void remove(long deptId) {
        SysDept dept = requireDept(deptId);
        if (deptMapper.countChildren(deptId) > 0) {
            throw new BizException(ErrorCode.HAS_RELATION, "该部门下存在子部门");
        }
        if (deptMapper.countUsers(deptId) > 0) {
            throw new BizException(ErrorCode.HAS_RELATION, "该部门下存在用户");
        }
        // 被角色 data_scope=2 引用时允许删除，删除后清理关联并失效权限缓存（F-20 规则 3）
        deptMapper.deleteRoleDeptRefs(deptId);
        String deletedName = LogicalDeleteHelper.deletedValue(dept.getDeptName(), deptId,
                LogicalDeleteHelper.MaxLen.DEPT_NAME);
        deptMapper.logicalDelete(deptId, deletedName);
    }

    // ==================== 内部 ====================
    /** 按主键取部门：跨租户 → A0302；不存在 → A0203（BUG-003 统一口径） */
    private SysDept requireDept(long deptId) {
        SysDept dept = deptMapper.selectById(deptId);
        if (dept != null) {
            return dept;
        }
        if (platformQuerySupport.findDeptAnyTenant(deptId) != null) {
            log.warn("安全事件 A0302：跨租户访问部门 deptId={}, currentTenant={}",
                    deptId, TenantContext.requireTenantId());
            throw new BizException(ErrorCode.TENANT_MISMATCH);
        }
        throw new BizException(ErrorCode.NOT_FOUND);
    }

    private String resolveAncestors(long parentId) {
        if (parentId == 0L) {
            return "0";
        }
        SysDept parent = requireDept(parentId);
        if (!MtConstants.STATUS_NORMAL.equals(parent.getStatus())) {
            throw new BizException(ErrorCode.STATE_NOT_ALLOWED, "上级部门已停用");
        }
        return parent.getAncestors() + "," + parent.getDeptId();
    }

    private void ensureNameUnique(long parentId, String deptName, Long excludeDeptId) {
        var wrapper = Wrappers.<SysDept>lambdaQuery()
                .eq(SysDept::getParentId, parentId)
                .eq(SysDept::getDeptName, deptName);
        if (excludeDeptId != null) {
            wrapper.ne(SysDept::getDeptId, excludeDeptId);
        }
        if (deptMapper.selectCount(wrapper) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "同级部门名称");
        }
    }

    /** 供数据权限使用：返回该部门及全部子孙（已按 id 去重） */
    public Set<Long> descendantsOf(long deptId) {
        Set<Long> result = new LinkedHashSet<>();
        collect(deptId, result);
        return result;
    }

    private void collect(long deptId, Set<Long> acc) {
        if (!acc.add(deptId)) {
            return;
        }
        List<SysDept> children = deptMapper.selectList(Wrappers.<SysDept>lambdaQuery()
                .eq(SysDept::getParentId, deptId));
        for (SysDept child : children) {
            collect(child.getDeptId(), acc);
        }
    }
}

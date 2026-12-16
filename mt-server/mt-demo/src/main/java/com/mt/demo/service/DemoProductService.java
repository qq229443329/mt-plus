package com.mt.demo.service;

import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mt.demo.dto.DemoProductDtos;
import com.mt.demo.entity.DemoProduct;
import com.mt.demo.mapper.DemoProductMapper;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.core.PageResult;
import com.mt.framework.mybatis.LogicalDeleteHelper;
import com.mt.framework.security.OwnershipChecker;
import com.mt.framework.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 示例商品 Service—— <b>接入示例：零改动权限内核</b>。
 * <p>
 * 本类只做三件事：① 声明 {@code @DS("demo")} 指定逻辑库；② 用 {@code @DataScope}（在 Mapper 上）
 * 声明数据权限列；③ 用 {@link OwnershipChecker} 做"先查后写"。
 * <b>没有</b>任何租户隔离、权限校验、数据范围拼装代码 —— 这些由 framework 拦截器与鉴权链自动完成。
 * <p>
 * {@code @DS} 标在 <b>Service 方法</b>上（Q-G3-04）：Mapper 是 MyBatis 代理 Bean，AOP 织入不可靠。
 * <p>
 * 约束：本类任何方法<b>不得</b>调用 framework/system 的 {@code sys_*} 查询
 * （{@code @DS("demo")} 作用域内所有 SQL 都会路由到 demo 库）。
 *
 * @author shang
 */
@Slf4j
@Service
public class DemoProductService {

    private final DemoProductMapper mapper;
    private final DemoProductProbeService probeService;
    private final OwnershipChecker ownershipChecker;

    public DemoProductService(DemoProductMapper mapper,
                              DemoProductProbeService probeService,
                              OwnershipChecker ownershipChecker) {
        this.mapper = mapper;
        this.probeService = probeService;
        this.ownershipChecker = ownershipChecker;
    }

    @DS("demo")
    public PageResult<DemoProductDtos.Resp> page(DemoProductDtos.Query query) {
        query.validate();
        Page<DemoProduct> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());
        IPage<DemoProduct> result = mapper.selectPageInScope(page, query);
        List<DemoProductDtos.Resp> list = new ArrayList<>();
        for (DemoProduct row : result.getRecords()) {
            list.add(toResp(row));
        }
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(), list);
    }

    @DS("demo")
    public DemoProductDtos.Resp detail(long productId) {
        return toResp(assertOwned(productId));
    }

    /** 归属校验（先查后写）：范围内 → 跨租户 A0302 → 本租户超范围 A0304 → 不存在 A0203 */
    @DS("demo")
    DemoProduct assertOwned(long productId) {
        long currentTenantId = TenantContext.requireTenantId();
        return ownershipChecker.assertOwned("demo_product", productId,
                mapper::selectByIdInScope,
                id -> mapper.selectByIdInTenant(id) != null,
                id -> {
                    DemoProduct any = probeService.findAnyTenant(id);
                    return any != null && any.getTenantId() != null && any.getTenantId() != currentTenantId;
                });
    }

    @DS("demo")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(DemoProductDtos.CreateReq req) {
        if (mapper.selectCount(Wrappers.<DemoProduct>lambdaQuery()
                .eq(DemoProduct::getProductCode, req.productCode().trim())) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "商品编码");
        }
        DemoProduct entity = new DemoProduct();
        entity.setProductCode(req.productCode().trim());
        entity.setProductName(req.productName().trim());
        entity.setDeptId(req.deptId());
        entity.setPrice(req.price());
        entity.setStock(req.stock());
        entity.setStatus(req.status() == null ? MtConstants.STATUS_NORMAL : req.status());
        entity.setRemark(req.remark());
        mapper.insert(entity);
        Map<String, Object> data = new HashMap<>();
        data.put("productId", entity.getProductId());
        return data;
    }

    @DS("demo")
    @Transactional(rollbackFor = Exception.class)
    public void update(DemoProductDtos.UpdateReq req) {
        if (req.productId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "商品ID不能为空");
        }
        if (req.productCode() != null) {
            throw new BizException(ErrorCode.FIELD_NOT_MODIFIABLE, "productCode");
        }
        // 先查后写（数据范围外 → A0304；跨租户 → A0302）
        assertOwned(req.productId());
        DemoProduct update = new DemoProduct();
        update.setProductId(req.productId());
        update.setProductName(req.productName().trim());
        update.setDeptId(req.deptId());
        update.setPrice(req.price());
        update.setStock(req.stock());
        update.setStatus(req.status());
        update.setRemark(req.remark());
        mapper.updateById(update);
    }

    @DS("demo")
    @Transactional(rollbackFor = Exception.class)
    public void remove(long productId) {
        DemoProduct existing = assertOwned(productId);
        String deletedCode = LogicalDeleteHelper.deletedValue(existing.getProductCode(), productId,
                LogicalDeleteHelper.MaxLen.PRODUCT_CODE);
        mapper.logicalDelete(productId, deletedCode);
    }

    /** 诊断：确认真的连到 demo 库（B4 冒烟证据，不对外暴露为业务接口） */
    @DS("demo")
    public String currentDatabase() {
        return mapper.currentDatabase();
    }

    private DemoProductDtos.Resp toResp(DemoProduct row) {
        return DemoProductDtos.Resp.builder()
                .productId(row.getProductId())
                .productCode(row.getProductCode())
                .productName(row.getProductName())
                .deptId(row.getDeptId())
                .price(row.getPrice())
                .stock(row.getStock())
                .status(row.getStatus())
                .createBy(row.getCreateBy())
                .createTime(row.getCreateTime())
                .build();
    }
}

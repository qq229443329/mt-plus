package com.mt.system.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.framework.core.MtConstants;
import com.mt.framework.core.PageResult;
import com.mt.framework.mybatis.LogicalDeleteHelper;
import com.mt.system.dto.DictDtos;
import com.mt.system.entity.SysDictData;
import com.mt.system.entity.SysDictType;
import com.mt.system.mapper.SysDictDataMapper;
import com.mt.system.mapper.SysDictTypeMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据字典。
 *
 * @author shang
 */
@Slf4j
@Service
public class DictService {

    private final SysDictTypeMapper typeMapper;
    private final SysDictDataMapper dataMapper;

    public DictService(SysDictTypeMapper typeMapper, SysDictDataMapper dataMapper) {
        this.typeMapper = typeMapper;
        this.dataMapper = dataMapper;
    }

    // ==================== 字典类型 ====================
    public PageResult<DictDtos.TypeResp> typePage(DictDtos.TypeQuery query) {
        query.validate();
        Page<SysDictType> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());
        var wrapper = Wrappers.<SysDictType>lambdaQuery();
        if (hasText(query.getDictType())) {
            wrapper.like(SysDictType::getDictType, query.getDictType().trim());
        }
        if (hasText(query.getDictName())) {
            wrapper.like(SysDictType::getDictName, query.getDictName().trim());
        }
        if (hasText(query.getStatus())) {
            wrapper.eq(SysDictType::getStatus, query.getStatus().trim());
        }
        wrapper.orderByAsc(SysDictType::getDictTypeId);
        IPage<SysDictType> result = typeMapper.selectPage(page, wrapper);
        List<DictDtos.TypeResp> list = new ArrayList<>();
        for (SysDictType row : result.getRecords()) {
            list.add(DictDtos.TypeResp.builder()
                    .dictTypeId(row.getDictTypeId())
                    .dictType(row.getDictType())
                    .dictName(row.getDictName())
                    .status(row.getStatus())
                    .remark(row.getRemark())
                    .createTime(row.getCreateTime())
                    .build());
        }
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(), list);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createType(DictDtos.TypeCreateReq req) {
        String dictType = req.dictType().trim();
        if (typeMapper.selectCount(Wrappers.<SysDictType>lambdaQuery()
                .eq(SysDictType::getDictType, dictType)) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "字典类型");
        }
        SysDictType entity = new SysDictType();
        entity.setDictType(dictType);
        entity.setDictName(req.dictName().trim());
        entity.setStatus(req.status() == null ? MtConstants.STATUS_NORMAL : req.status());
        entity.setRemark(req.remark());
        typeMapper.insert(entity);
        Map<String, Object> data = new HashMap<>();
        data.put("dictTypeId", entity.getDictTypeId());
        return data;
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateType(DictDtos.TypeUpdateReq req) {
        if (req.dictTypeId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "字典类型ID不能为空");
        }
        if (req.dictType() != null) {
            throw new BizException(ErrorCode.FIELD_NOT_MODIFIABLE, "dictType");
        }
        requireType(req.dictTypeId());
        SysDictType update = new SysDictType();
        update.setDictTypeId(req.dictTypeId());
        update.setDictName(req.dictName().trim());
        update.setStatus(req.status());
        update.setRemark(req.remark());
        typeMapper.updateById(update);
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeType(long dictTypeId) {
        SysDictType type = requireType(dictTypeId);
        long items = dataMapper.selectCount(Wrappers.<SysDictData>lambdaQuery()
                .eq(SysDictData::getDictType, type.getDictType()));
        if (items > 0) {
            throw new BizException(ErrorCode.HAS_RELATION, "该字典下仍有字典项");
        }
        String deletedType = LogicalDeleteHelper.deletedValue(type.getDictType(), dictTypeId,
                LogicalDeleteHelper.MaxLen.DICT_TYPE);
        String deletedName = LogicalDeleteHelper.deletedValue(type.getDictName(), dictTypeId, 100);
        typeMapper.logicalDelete(dictTypeId, deletedType, deletedName);
    }

    // ==================== 字典项 ====================
    /** C5：前端下拉（仅启用项，不分页） */
    public List<DictDtos.DataOptionResp> dataOptions(String dictType) {
        List<SysDictData> rows = dataMapper.selectList(Wrappers.<SysDictData>lambdaQuery()
                .eq(SysDictData::getDictType, dictType.trim())
                .eq(SysDictData::getStatus, MtConstants.STATUS_NORMAL)
                .orderByAsc(SysDictData::getSort)
                .orderByAsc(SysDictData::getDictDataId));
        return rows.stream()
                .map(r -> new DictDtos.DataOptionResp(r.getDictLabel(), r.getDictValue(), r.getSort()))
                .toList();
    }

    /** C9：管理视角分页（含停用项，v1.3 新增） */
    public PageResult<DictDtos.DataResp> dataPage(DictDtos.DataQuery query) {
        query.validate();
        Page<SysDictData> page = new Page<>(query.resolvePageNum(), query.resolvePageSize());
        var wrapper = Wrappers.<SysDictData>lambdaQuery()
                .eq(SysDictData::getDictType, query.getDictType().trim());
        if (hasText(query.getDictLabel())) {
            wrapper.like(SysDictData::getDictLabel, query.getDictLabel().trim());
        }
        if (hasText(query.getStatus())) {
            wrapper.eq(SysDictData::getStatus, query.getStatus().trim());
        }
        wrapper.orderByAsc(SysDictData::getSort).orderByAsc(SysDictData::getDictDataId);
        IPage<SysDictData> result = dataMapper.selectPage(page, wrapper);
        List<DictDtos.DataResp> list = new ArrayList<>();
        for (SysDictData row : result.getRecords()) {
            list.add(DictDtos.DataResp.builder()
                    .dictDataId(row.getDictDataId())
                    .tenantId(row.getTenantId())
                    .dictType(row.getDictType())
                    .dictLabel(row.getDictLabel())
                    .dictValue(row.getDictValue())
                    .sort(row.getSort())
                    .status(row.getStatus())
                    .remark(row.getRemark())
                    .createTime(row.getCreateTime())
                    .updateTime(row.getUpdateTime())
                    .build());
        }
        return PageResult.of(result.getTotal(), query.resolvePageNum(), query.resolvePageSize(), list);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createData(DictDtos.DataCreateReq req) {
        String dictType = req.dictType().trim();
        requireTypeByCode(dictType);
        if (dataMapper.selectCount(Wrappers.<SysDictData>lambdaQuery()
                .eq(SysDictData::getDictType, dictType)
                .eq(SysDictData::getDictValue, req.dictValue().trim())) > 0) {
            throw new BizException(ErrorCode.DUPLICATE_KEY, "字典值");
        }
        SysDictData entity = new SysDictData();
        entity.setDictType(dictType);
        entity.setDictLabel(req.dictLabel().trim());
        entity.setDictValue(req.dictValue().trim());
        entity.setSort(req.sort());
        entity.setStatus(req.status() == null ? MtConstants.STATUS_NORMAL : req.status());
        entity.setRemark(req.remark());
        dataMapper.insert(entity);
        Map<String, Object> data = new HashMap<>();
        data.put("dictDataId", entity.getDictDataId());
        return data;
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateData(DictDtos.DataUpdateReq req) {
        if (req.dictDataId() == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "字典项ID不能为空");
        }
        SysDictData existing = dataMapper.selectById(req.dictDataId());
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        SysDictData update = new SysDictData();
        update.setDictDataId(existing.getDictDataId());
        update.setDictLabel(req.dictLabel().trim());
        update.setDictValue(req.dictValue().trim());
        update.setSort(req.sort());
        update.setStatus(req.status());
        update.setRemark(req.remark());
        dataMapper.updateById(update);
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeData(long dictDataId) {
        SysDictData existing = dataMapper.selectById(dictDataId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        String deletedValue = LogicalDeleteHelper.deletedValue(existing.getDictValue(), dictDataId,
                LogicalDeleteHelper.MaxLen.DICT_VALUE);
        dataMapper.logicalDelete(dictDataId, deletedValue);
    }

    // ==================== 内部 ====================
    private SysDictType requireType(long dictTypeId) {
        SysDictType type = typeMapper.selectById(dictTypeId);
        if (type == null) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        return type;
    }

    private void requireTypeByCode(String dictType) {
        if (typeMapper.selectCount(Wrappers.<SysDictType>lambdaQuery()
                .eq(SysDictType::getDictType, dictType)) == 0) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}

package com.mt.system.service;

import com.mt.framework.core.BizException;
import com.mt.framework.core.ErrorCode;
import com.mt.system.entity.SysDictType;
import com.mt.system.mapper.SysDictDataMapper;
import com.mt.system.mapper.SysDictTypeMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 字典类型删除有关联项时。
 *
 * @author shang
 */
@ExtendWith(MockitoExtension.class)
class DictServiceRemoveTypeTest {

    @Mock
    private SysDictTypeMapper typeMapper;
    @Mock
    private SysDictDataMapper dataMapper;

    @InjectMocks
    private DictService dictService;

    @Test
    @DisplayName("删除类型：仍有字典项 → HAS_RELATION")
    void removeTypeWithItemsThrows() {
        SysDictType type = new SysDictType();
        type.setDictTypeId(10L);
        type.setDictType("sys_user_sex");
        type.setDictName("性别");
        when(typeMapper.selectById(10L)).thenReturn(type);
        when(dataMapper.selectCount(any())).thenReturn(3L);

        assertThatThrownBy(() -> dictService.removeType(10L))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> org.assertj.core.api.Assertions.assertThat(((BizException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.HAS_RELATION));

        verify(typeMapper, never()).logicalDelete(org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
    }
}
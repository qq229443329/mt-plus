package com.mt.framework.mybatis;

import com.mt.framework.core.MtConstants;
import com.mt.framework.tenant.TenantContext;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 审计字段与租户字段自动填充。
 * <p>
 * {@code tenantId} 采用 <b>强制覆盖</b>：无论实体已设何值，一律以会话租户为准
 * 这是"防篡改"的第二层保障。
 *
 * @author shang
 */
@Component
public class MtMetaObjectHandler implements com.baomidou.mybatisplus.core.handlers.MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();
        Long userId = safeUserId();
        long tenantId = TenantContext.requireTenantId();

        strictInsertFill(metaObject, "tenantId", Long.class, tenantId);
        // 强制覆盖：忽略实体已设值
        if (metaObject.hasSetter("tenantId")) {
            setFieldValByName("tenantId", tenantId, metaObject);
        }
        strictInsertFill(metaObject, "createBy", Long.class, userId);
        strictInsertFill(metaObject, "createTime", LocalDateTime.class, now);
        strictInsertFill(metaObject, "updateBy", Long.class, userId);
        strictInsertFill(metaObject, "updateTime", LocalDateTime.class, now);
        strictInsertFill(metaObject, "delFlag", String.class, MtConstants.DEL_FLAG_NORMAL);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        if (metaObject.hasSetter("updateBy")) {
            setFieldValByName("updateBy", safeUserId(), metaObject);
        }
        if (metaObject.hasSetter("updateTime")) {
            setFieldValByName("updateTime", LocalDateTime.now(), metaObject);
        }
    }

    private Long safeUserId() {
        return TenantContext.isPresent() ? TenantContext.requireUserId() : 0L;
    }
}

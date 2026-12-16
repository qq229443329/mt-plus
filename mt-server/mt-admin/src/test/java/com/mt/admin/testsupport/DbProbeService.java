package com.mt.admin.testsupport;

import com.mt.demo.mapper.DbProbeMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 读写路由探针服务（仅测试用）。
 *
 * @author shang
 */
@Service
public class DbProbeService {

    private final DbProbeMapper mapper;

    public DbProbeService(DbProbeMapper mapper) {
        this.mapper = mapper;
    }

    /** 纯读：应走从库 */
    public String readCatalog() {
        return mapper.currentCatalog();
    }

    /** 写后读（同一请求链路内）：应强制主库 */
    public String readCatalogAfterWrite() {
        mapper.noopWrite();
        return mapper.currentCatalog();
    }

    /** 事务内读：应强制主库 */
    @Transactional
    public String readCatalogInTx() {
        return mapper.currentCatalog();
    }
}

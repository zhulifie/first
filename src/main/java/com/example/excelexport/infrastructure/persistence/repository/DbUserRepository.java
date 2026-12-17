package com.example.excelexport.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.excelexport.domain.auth.AppUser;
import com.example.excelexport.domain.auth.DuplicateUsernameException;
import com.example.excelexport.domain.auth.UserRepository;
import com.example.excelexport.infrastructure.persistence.dataobject.AppUserDO;
import com.example.excelexport.infrastructure.persistence.mapper.AppUserMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class DbUserRepository implements UserRepository {

    private final AppUserMapper appUserMapper;

    public DbUserRepository(AppUserMapper appUserMapper) {
        this.appUserMapper = appUserMapper;
    }

    @Override
    public Optional<AppUser> findByUsername(String username) {
        AppUserDO found = appUserMapper.selectOne(
                new LambdaQueryWrapper<AppUserDO>().eq(AppUserDO::getUsername, username));
        return Optional.ofNullable(found).map(DbUserRepository::toDomain);
    }

    @Override
    public AppUser save(AppUser user) {
        AppUserDO row = toDataObject(user);
        try {
            appUserMapper.insert(row);
        } catch (DuplicateKeyException e) {
            // username 唯一索引冲突（包括并发注册的竞态）统一转成领域异常。
            throw new DuplicateUsernameException();
        }
        return toDomain(row);
    }

    private static AppUserDO toDataObject(AppUser user) {
        AppUserDO row = new AppUserDO();
        row.setId(user.getId());
        row.setUsername(user.getUsername());
        row.setPasswordHash(user.getPasswordHash());
        row.setCreatedTime(user.getCreatedTime());
        row.setUpdatedTime(user.getUpdatedTime());
        return row;
    }

    private static AppUser toDomain(AppUserDO row) {
        return new AppUser(row.getId(), row.getUsername(), row.getPasswordHash(),
                row.getCreatedTime(), row.getUpdatedTime());
    }
}

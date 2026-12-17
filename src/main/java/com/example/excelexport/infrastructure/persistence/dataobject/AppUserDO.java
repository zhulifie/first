package com.example.excelexport.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * app_user 的持久化对象，只在基础设施层使用。
 * username 列需建唯一索引，重复注册靠它兜底。
 */
@Data
@TableName("app_user")
public class AppUserDO {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    @ToString.Exclude
    private String passwordHash;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}

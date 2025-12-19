package com.haplo.repository;

import com.haplo.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
    // 自动生成根据用户名查询的方法
    User findByUsername(String username);
}
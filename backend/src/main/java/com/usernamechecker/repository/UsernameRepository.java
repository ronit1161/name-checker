package com.usernamechecker.repository;

import com.usernamechecker.entity.Username;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import org.springframework.data.domain.Pageable;

public interface UsernameRepository extends JpaRepository<Username, Long> {
    boolean existsByUsername(String username);

    List<Username> findByIdGreaterThanOrderByIdAsc(Long id, Pageable pageable);
}

package com.usernamechecker.repository;

import com.usernamechecker.entity.Username;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UsernameRepository extends JpaRepository<Username, Long> {
    boolean existsByUsername(String username);

    @Query("select u.id as id, u.username as username from Username u "
            + "where u.id > :afterId order by u.id asc")
    List<BloomEntry> findBloomEntriesAfterId(@Param("afterId") Long afterId, Pageable pageable);

    interface BloomEntry {
        Long getId();

        String getUsername();
    }
}

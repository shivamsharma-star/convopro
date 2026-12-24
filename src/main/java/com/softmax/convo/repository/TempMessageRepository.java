package com.softmax.convo.repository;

import com.softmax.convo.model.TempMessageEntity;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import jakarta.transaction.Transactional;

import java.util.List;

public interface TempMessageRepository
        extends JpaRepository<TempMessageEntity, Long> {

    List<TempMessageEntity> findByReceiverId(Long receiverId);

    @Modifying
    @Transactional
    @Query("delete from TempMessageEntity t where t.receiverId = :rid")
    void deleteByReceiverId(@Param("rid") Long receiverId);
}


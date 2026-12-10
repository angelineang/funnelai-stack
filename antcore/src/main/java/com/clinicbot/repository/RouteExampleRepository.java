package com.clinicbot.repository;

import com.clinicbot.domain.RouteExample;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RouteExampleRepository extends JpaRepository<RouteExample, Long> {

    /** Newest first, one page at a time, so start-up never holds every embedding at once. */
    List<RouteExample> findAllByOrderByCreatedAtDescChatLogIdDesc(Pageable pageable);
}

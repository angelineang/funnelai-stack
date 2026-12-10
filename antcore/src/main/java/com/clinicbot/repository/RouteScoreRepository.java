package com.clinicbot.repository;

import com.clinicbot.domain.RouteScore;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface RouteScoreRepository extends JpaRepository<RouteScore, Long> {

    /** industry, stage, model, good, bad, updatedAt for every row. Plain values, so a re-read is never stale. */
    @Query("select r.industry, r.stage, r.model, r.good, r.bad, r.updatedAt from RouteScore r")
    List<Object[]> counts();

    /**
     * Adds the two deltas to one row in a single statement, creating the row when it is missing.
     * A delta may be negative when a rating is withdrawn. A count never drops below zero.
     */
    @Modifying
    @Query(value = "insert into route_score (industry, stage, model, good, bad, updated_at) "
            + "values (?1, ?2, ?3, greatest(0, ?4), greatest(0, ?5), now()) "
            + "on conflict (industry, stage, model) do update set "
            + "good = greatest(0, route_score.good + ?4), "
            + "bad = greatest(0, route_score.bad + ?5), "
            + "updated_at = now()", nativeQuery = true)
    int add(String industry, String stage, String model, int good, int bad);
}

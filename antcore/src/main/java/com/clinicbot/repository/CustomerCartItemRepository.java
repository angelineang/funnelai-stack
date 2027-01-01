package com.clinicbot.repository;

import com.clinicbot.domain.CustomerCartItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomerCartItemRepository extends JpaRepository<CustomerCartItem, Long> {
    List<CustomerCartItem> findByCartIdOrderByIdAsc(Long cartId);
    void deleteByCartId(Long cartId);
}

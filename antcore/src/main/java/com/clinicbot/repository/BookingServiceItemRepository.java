package com.clinicbot.repository;
import com.clinicbot.domain.BookingServiceItem;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant; import java.util.List;
public interface BookingServiceItemRepository extends JpaRepository<BookingServiceItem, Long> {
 List<BookingServiceItem> findByTenantIdOrderByNameAsc(Long tenantId);
}

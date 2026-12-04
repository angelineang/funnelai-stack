package com.clinicbot.service;

import com.clinicbot.domain.PlatformSetting;
import com.clinicbot.repository.PlatformSettingRepository;
import com.clinicbot.util.TimeoutPolicy;
import org.springframework.boot.CommandLineRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads and stores the single platform login kick-out. Missing row is inserted as 10 minutes. */
@Service
public class PlatformSettingService implements CommandLineRunner {

    private final PlatformSettingRepository repository;

    public PlatformSettingService(PlatformSettingRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        idleMinutes();
    }

    @Transactional
    public int idleMinutes() {
        PlatformSetting row = repository.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
        if (row != null) {
            return TimeoutPolicy.idleMinutes(row.getIdleMinutes());
        }
        PlatformSetting created = new PlatformSetting();
        created.setId(Long.valueOf(PlatformSetting.ROW_ID));
        created.setIdleMinutes(TimeoutPolicy.DEFAULT_IDLE_MINUTES);
        try {
            repository.saveAndFlush(created);
        } catch (DataIntegrityViolationException ex) {
            return TimeoutPolicy.DEFAULT_IDLE_MINUTES;
        }
        return TimeoutPolicy.DEFAULT_IDLE_MINUTES;
    }

    @Transactional
    public int saveIdleMinutes(int minutes) {
        int accepted = TimeoutPolicy.requireIdleMinutes(minutes);
        PlatformSetting row = repository.findById(Long.valueOf(PlatformSetting.ROW_ID)).orElse(null);
        if (row == null) {
            row = new PlatformSetting();
            row.setId(Long.valueOf(PlatformSetting.ROW_ID));
        }
        row.setIdleMinutes(accepted);
        repository.save(row);
        return accepted;
    }
}

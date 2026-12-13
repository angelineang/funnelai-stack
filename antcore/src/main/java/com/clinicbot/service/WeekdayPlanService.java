package com.clinicbot.service;

import com.clinicbot.domain.SocialPlatform;
import com.clinicbot.domain.SocialPost;
import com.clinicbot.domain.Tenant;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One sentence creates one video job and one Facebook post per named day.
 * The video length stays in the prompt. The file is not attached to the posts.
 */
@Service
public class WeekdayPlanService {

    static final String NOTE = "One video job is saved. The length stays in the prompt; the video engine uses its own duration. "
            + "One Facebook post is scheduled for each day at 10:00 Asia/Kuala Lumpur. "
            + "The video file is not attached to those posts.";

    private final VideoJobService videoJobService;
    private final SocialAutoPosterService socialAutoPosterService;

    public WeekdayPlanService(VideoJobService videoJobService, SocialAutoPosterService socialAutoPosterService) {
        this.videoJobService = videoJobService;
        this.socialAutoPosterService = socialAutoPosterService;
    }

    public Map<String, Object> run(Tenant tenant, String text) {
        WeekdayCommand command = WeekdayCommand.parse(text);
        String prompt = command.caption + "\nLength: " + command.seconds + " seconds.";
        Map<String, Object> video = videoJobService.create(tenant, command.seconds + "s video", prompt);
        LocalDateTime now = LocalDateTime.now(WeekdayCommand.ZONE);
        List<Instant> times = WeekdayCommand.scheduleAt(command.days, now, 10);
        List<Map<String, Object>> posts = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < command.days.size() && i < times.size(); i++) {
            DayOfWeek day = command.days.get(i);
            SocialPost saved = socialAutoPosterService.schedule(
                    tenant,
                    SocialPlatform.FACEBOOK,
                    tenant.getLocale(),
                    command.caption,
                    null,
                    times.get(i),
                    "weekday");
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("id", saved.getId());
            row.put("day", day.name());
            row.put("platform", saved.getPlatform() == null ? "FACEBOOK" : saved.getPlatform().name());
            row.put("status", saved.getStatus() == null ? "" : saved.getStatus().name());
            row.put("scheduledAt", saved.getScheduledAt() == null ? times.get(i).toString() : saved.getScheduledAt().toString());
            posts.add(row);
        }
        List<String> days = new ArrayList<String>();
        for (DayOfWeek day : command.days) {
            days.add(day.name());
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("seconds", Integer.valueOf(command.seconds));
        out.put("days", days);
        out.put("platform", "FACEBOOK");
        out.put("video", video);
        out.put("posts", posts);
        out.put("note", NOTE);
        return out;
    }
}

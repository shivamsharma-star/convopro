package com.softmax.convo.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.softmax.convo.model.User;
import com.softmax.convo.model.UserReport;
import com.softmax.convo.repository.UserReportRepository;
import com.softmax.convo.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/reports")
public class ReportController {

    private final UserReportRepository reportRepo;
    private final UserRepository userRepo;
    private final ObjectMapper mapper;

    public ReportController(
            UserReportRepository reportRepo,
            UserRepository userRepo,
            ObjectMapper mapper
    ) {
        this.reportRepo = reportRepo;
        this.userRepo = userRepo;
        this.mapper = mapper;
    }

    @PostMapping
    public ResponseEntity<?> submitReport(@RequestBody Map<String, Object> body) {
        Long reporterId = toLong(body.get("reporterId"));
        Long reportedUserId = toLong(body.get("reportedUserId"));
        if (reporterId == null || reportedUserId == null || reporterId <= 0 || reportedUserId <= 0) {
            return ResponseEntity.badRequest().body(Map.of("error", "reporterId and reportedUserId are required."));
        }

        User reporter = userRepo.findById(reporterId).orElse(null);
        User reported = userRepo.findById(reportedUserId).orElse(null);

        String reason = body.get("reason") == null ? "Inappropriate behavior" : body.get("reason").toString().trim();
        String note = body.get("note") == null ? "" : body.get("note").toString().trim();
        Object rawMsgs = body.get("recentMessages");
        String msgsJson = "[]";
        try {
            if (rawMsgs instanceof List<?> list) {
                // Keep at most 4 recent messages as evidence.
                List<?> trimmed = list.size() > 4 ? list.subList(list.size() - 4, list.size()) : list;
                msgsJson = mapper.writeValueAsString(trimmed);
            }
        } catch (Exception ignored) {
        }

        UserReport report = new UserReport();
        report.setReporterId(reporterId);
        report.setReporterName(reporter != null
                ? (reporter.getFullName() != null && !reporter.getFullName().isBlank() ? reporter.getFullName() : reporter.getUsername())
                : (body.get("reporterName") == null ? "User #" + reporterId : body.get("reporterName").toString()));
        report.setReportedUserId(reportedUserId);
        report.setReportedUserName(reported != null
                ? (reported.getFullName() != null && !reported.getFullName().isBlank() ? reported.getFullName() : reported.getUsername())
                : (body.get("reportedUserName") == null ? "User #" + reportedUserId : body.get("reportedUserName").toString()));
        report.setGroupId(toLong(body.get("groupId")));
        report.setWorkspaceId(toLong(body.get("workspaceId")));
        report.setReason(reason.length() > 120 ? reason.substring(0, 120) : reason);
        report.setNote(note);
        report.setRecentMessagesJson(msgsJson);
        report.setStatus("OPEN");
        report.setAdminAction("NONE");
        report.setCreatedAt(LocalDateTime.now());

        UserReport saved = reportRepo.save(report);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "ok", true,
                "reportId", saved.getId(),
                "status", saved.getStatus()
        ));
    }

    private Long toLong(Object v) {
        if (v == null) return null;
        try {
            return Long.valueOf(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}

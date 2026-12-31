package com.softmax.convo.controller;

import com.softmax.convo.service.WorkspaceService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/workspaces")
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    public WorkspaceController(WorkspaceService workspaceService) {
        this.workspaceService = workspaceService;
    }

    @PostMapping
    public ResponseEntity<?> create(@RequestBody Map<String, Object> body) {
        try {
            Long creatorId = getLong(body, "creatorId");
            String code = getString(body, "workspaceCode");
            String name = getString(body, "name");
            String category = getString(body, "category");
            String location = getString(body, "location");
            Double latitude = getDouble(body, "latitude");
            Double longitude = getDouble(body, "longitude");
            Boolean isPublic = getBoolean(body, "isPublic");
            Boolean showOnMap = getBoolean(body, "showOnMap");
            String about = getString(body, "about");
            String extraInfo = getString(body, "extraInfo");
            String avatarUrl = getString(body, "avatarUrl");
            String avatarPhotosJson = getString(body, "avatarPhotosJson");
            List<Long> adminIds = getLongList(body, "adminIds");
            return ResponseEntity.status(HttpStatus.CREATED).body(
                    workspaceService.createWorkspace(
                            creatorId, code, name, category, location, latitude, longitude, isPublic, showOnMap, about,
                            extraInfo, avatarUrl, avatarPhotosJson, adminIds
                    )
            );
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/check-code")
    public boolean checkCode(@RequestParam String code) {
        return workspaceService.isCodeAvailable(code);
    }

    @GetMapping("/user")
    public List<Map<String, Object>> getForAdmin(@RequestParam Long userId) {
        return workspaceService.getWorkspacesForAdmin(userId);
    }

    @GetMapping("/{id:\\d+}")
    public ResponseEntity<?> getById(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(workspaceService.getWorkspaceById(id));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/batch")
    public List<Map<String, Object>> getBatch(@RequestParam List<Long> ids) {
        return workspaceService.getWorkspacesByIds(ids);
    }

    @GetMapping("/search")
    public List<Map<String, Object>> search(
            @RequestParam(required = false, defaultValue = "") String keyword,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng,
            @RequestParam(required = false) Double maxKm,
            @RequestParam(required = false, defaultValue = "false") boolean mapOnly
    ) {
        return workspaceService.searchWorkspaces(keyword, lat, lng, maxKm, mapOnly);
    }

    @PostMapping("/update")
    public ResponseEntity<?> update(@RequestBody Map<String, Object> body) {
        try {
            Long workspaceId = getLong(body, "workspaceId");
            Long requesterId = getLong(body, "requesterId");
            return ResponseEntity.ok(
                    workspaceService.updateWorkspace(
                            workspaceId,
                            requesterId,
                            getString(body, "name"),
                            getString(body, "category"),
                            getString(body, "location"),
                            getDouble(body, "latitude"),
                            getDouble(body, "longitude"),
                            getBoolean(body, "isPublic"),
                            getBoolean(body, "showOnMap"),
                            getString(body, "about"),
                            getString(body, "extraInfo"),
                            getString(body, "avatarUrl"),
                            getString(body, "avatarPhotosJson")
                    )
            );
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/add-admin")
    public ResponseEntity<?> addAdmin(@RequestBody Map<String, Object> body) {
        try {
            Long workspaceId = getLong(body, "workspaceId");
            Long requesterId = getLong(body, "requesterId");
            Long targetUserId = getLong(body, "targetUserId");
            return ResponseEntity.ok(workspaceService.addAdmin(workspaceId, requesterId, targetUserId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/remove-admin")
    public ResponseEntity<?> removeAdmin(@RequestBody Map<String, Object> body) {
        try {
            Long workspaceId = getLong(body, "workspaceId");
            Long requesterId = getLong(body, "requesterId");
            Long targetUserId = getLong(body, "targetUserId");
            return ResponseEntity.ok(workspaceService.removeAdmin(workspaceId, requesterId, targetUserId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/delete")
    public ResponseEntity<?> delete(@RequestBody Map<String, Object> body) {
        try {
            Long workspaceId = getLong(body, "workspaceId");
            Long requesterId = getLong(body, "requesterId");
            workspaceService.deleteWorkspace(workspaceId, requesterId);
            return ResponseEntity.ok(Map.of("deleted", true, "workspaceId", workspaceId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private Long getLong(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        try {
            return Long.valueOf(v.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Boolean getBoolean(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(v.toString());
    }

    private Double getDouble(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        try {
            double d = Double.parseDouble(v.toString());
            return Double.isFinite(d) ? d : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String getString(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? null : v.toString();
    }

    private List<Long> getLongList(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (!(v instanceof List<?> list)) return List.of();
        List<Long> result = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item == null) continue;
            try {
                result.add(Long.valueOf(item.toString()));
            } catch (NumberFormatException ignored) {}
        }
        return result;
    }
}

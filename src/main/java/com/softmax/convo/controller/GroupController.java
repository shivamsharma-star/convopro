package com.softmax.convo.controller;

import com.softmax.convo.service.GroupService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/groups")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @PostMapping
    public ResponseEntity<?> createGroup(@RequestBody Map<String, Object> body) {
        try {
            Long adminId = getLong(body, "adminId");
            String name = getString(body, "name");
            String description = getString(body, "description");
            String avatarUrl = getString(body, "avatarUrl");
            String avatarPhotosJson = getString(body, "avatarPhotosJson");
            List<Long> memberIds = getLongList(body, "memberIds");
            Map<String, Object> created = groupService.createGroup(
                    adminId, name, description, avatarUrl, avatarPhotosJson, memberIds
            );
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/user")
    public List<Map<String, Object>> getGroupsForUser(@RequestParam Long userId) {
        return groupService.getGroupsForUser(userId);
    }

    @GetMapping("/detail")
    public ResponseEntity<?> getGroupDetail(
            @RequestParam Long groupId,
            @RequestParam(required = false) Long userId
    ) {
        try {
            return ResponseEntity.ok(groupService.getGroupDetail(groupId, userId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/add-members")
    public ResponseEntity<?> addMembers(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            List<Long> memberIds = getLongList(body, "memberIds");
            return ResponseEntity.ok(groupService.addMembers(groupId, requesterId, memberIds));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/remove-member")
    public ResponseEntity<?> removeMember(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            Long targetUserId = getLong(body, "targetUserId");
            return ResponseEntity.ok(groupService.removeMember(groupId, requesterId, targetUserId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/update")
    public ResponseEntity<?> updateGroup(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            String name = getString(body, "name");
            String description = getString(body, "description");
            String avatarUrl = getString(body, "avatarUrl");
            String avatarPhotosJson = getString(body, "avatarPhotosJson");
            Boolean allowCodeJoin = getBoolean(body, "allowCodeJoin");
            Boolean requireAdminApproval = getBoolean(body, "requireAdminApproval");
            return ResponseEntity.ok(
                    groupService.updateGroup(
                            groupId, requesterId, name, description, avatarUrl, avatarPhotosJson,
                            allowCodeJoin, requireAdminApproval
                    )
            );
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/promote-admin")
    public ResponseEntity<?> promoteAdmin(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            Long targetUserId = getLong(body, "targetUserId");
            return ResponseEntity.ok(groupService.promoteAdmin(groupId, requesterId, targetUserId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/demote-admin")
    public ResponseEntity<?> demoteAdmin(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            Long targetUserId = getLong(body, "targetUserId");
            return ResponseEntity.ok(groupService.demoteAdmin(groupId, requesterId, targetUserId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/join")
    public ResponseEntity<?> joinByLink(@RequestBody Map<String, Object> body) {
        try {
            String inviteLink = getString(body, "inviteLink");
            Long userId = getLong(body, "userId");
            return ResponseEntity.ok(groupService.joinByInviteLink(inviteLink, userId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/join-requests")
    public ResponseEntity<?> getJoinRequests(
            @RequestParam Long groupId,
            @RequestParam Long requesterId
    ) {
        try {
            return ResponseEntity.ok(groupService.getPendingJoinRequests(groupId, requesterId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/join-requests/approve")
    public ResponseEntity<?> approveJoinRequest(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            Long targetUserId = getLong(body, "targetUserId");
            return ResponseEntity.ok(groupService.approveJoinRequest(groupId, requesterId, targetUserId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/join-requests/reject")
    public ResponseEntity<?> rejectJoinRequest(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            Long targetUserId = getLong(body, "targetUserId");
            return ResponseEntity.ok(groupService.rejectJoinRequest(groupId, requesterId, targetUserId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/transfer-admin")
    public ResponseEntity<?> transferAdmin(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            Long newAdminId = getLong(body, "newAdminId");
            return ResponseEntity.ok(groupService.transferAdmin(groupId, requesterId, newAdminId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/regenerate-code")
    public ResponseEntity<?> regenerateCode(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            return ResponseEntity.ok(groupService.regenerateJoinCode(groupId, requesterId));
        } catch (SecurityException e) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/delete")
    public ResponseEntity<?> deleteGroup(@RequestBody Map<String, Object> body) {
        try {
            Long groupId = getLong(body, "groupId");
            Long requesterId = getLong(body, "requesterId");
            groupService.deleteGroup(groupId, requesterId);
            return ResponseEntity.ok(Map.of("deleted", true, "groupId", groupId));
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

    private String getString(Map<String, Object> map, String key) {
        Object v = map.get(key);
        return v == null ? null : v.toString();
    }

    private Boolean getBoolean(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) return null;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(v.toString());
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

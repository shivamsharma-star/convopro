package com.softmax.convo.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.softmax.convo.model.ChatGroup;
import com.softmax.convo.model.GroupJoinRequest;
import com.softmax.convo.model.GroupMember;
import com.softmax.convo.model.User;
import com.softmax.convo.repository.ChatGroupRepository;
import com.softmax.convo.repository.GroupJoinRequestRepository;
import com.softmax.convo.repository.GroupMemberRepository;
import com.softmax.convo.repository.UserRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class GroupService {

    public static final int MAX_GROUP_PHOTOS = 5;

    private final ChatGroupRepository groupRepo;
    private final GroupMemberRepository memberRepo;
    private final GroupJoinRequestRepository joinRequestRepo;
    private final UserRepository userRepo;
    private final TempMessageService tempService;
    private final ObjectMapper mapper;

    public GroupService(
            ChatGroupRepository groupRepo,
            GroupMemberRepository memberRepo,
            GroupJoinRequestRepository joinRequestRepo,
            UserRepository userRepo,
            TempMessageService tempService,
            ObjectMapper mapper
    ) {
        this.groupRepo = groupRepo;
        this.memberRepo = memberRepo;
        this.joinRequestRepo = joinRequestRepo;
        this.userRepo = userRepo;
        this.tempService = tempService;
        this.mapper = mapper;
    }

    public boolean isMember(Long groupId, Long userId) {
        if (groupId == null || userId == null) return false;
        return memberRepo.existsByGroupIdAndUserId(groupId, userId);
    }

    public boolean isAdmin(ChatGroup group, Long userId) {
        if (group == null || userId == null) return false;
        if (userId.equals(group.getAdminId())) return true;
        return parseAdminIds(group.getAdminIdsJson()).contains(userId);
    }

    public List<Long> getMemberUserIds(Long groupId) {
        if (groupId == null) return List.of();
        return memberRepo.findMemberUserIds(groupId);
    }

    @Transactional
    public Map<String, Object> createGroup(
            Long adminId,
            String name,
            String description,
            String avatarUrl,
            String avatarPhotosJson,
            Collection<Long> memberIds
    ) {
        if (adminId == null) throw new IllegalArgumentException("adminId is required");
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Group name is required");
        }

        List<String> photos = normalizePhotos(avatarPhotosJson, avatarUrl);
        String inviteCode = generateInviteLink();

        LocalDateTime now = LocalDateTime.now();
        ChatGroup group = new ChatGroup();
        group.setName(name.trim());
        group.setDescription(description == null ? "" : description.trim());
        group.setAvatarUrl(photos.isEmpty() ? avatarUrl : photos.get(0));
        group.setAvatarPhotosJson(toJson(photos));
        group.setInviteLink(inviteCode);
        group.setAdminId(adminId);
        group.setAdminIdsJson(toJson(List.of(adminId)));
        group.setCreatedAt(now);
        group.setUpdatedAt(now);
        ChatGroup saved = groupRepo.save(group);

        Set<Long> uniqueIds = new LinkedHashSet<>();
        uniqueIds.add(adminId);
        if (memberIds != null) {
            for (Long mid : memberIds) {
                if (mid != null) uniqueIds.add(mid);
            }
        }

        List<GroupMember> members = new ArrayList<>(uniqueIds.size());
        for (Long uid : uniqueIds) {
            GroupMember gm = new GroupMember();
            gm.setGroupId(saved.getId());
            gm.setUserId(uid);
            gm.setRole(uid.equals(adminId) ? GroupMember.ROLE_ADMIN : GroupMember.ROLE_MEMBER);
            gm.setJoinedAt(now);
            members.add(gm);
        }
        memberRepo.saveAll(members);

        return buildGroupDto(saved, members);
    }

    public List<Map<String, Object>> getGroupsForUser(Long userId) {
        if (userId == null) return List.of();
        List<Long> groupIds = memberRepo.findGroupIdsByUserId(userId);
        if (groupIds.isEmpty()) return List.of();

        List<ChatGroup> groups = groupRepo.findByIdInOrderByUpdatedAtDesc(groupIds);
        List<GroupMember> allMembers = memberRepo.findByGroupIdInOrderByJoinedAtAsc(groupIds);

        Set<Long> allUserIds = allMembers.stream()
                .map(GroupMember::getUserId)
                .collect(Collectors.toSet());
        Map<Long, User> userMap = userRepo.findAllById(allUserIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        Map<Long, List<GroupMember>> byGroup = allMembers.stream()
                .collect(Collectors.groupingBy(GroupMember::getGroupId));

        List<Map<String, Object>> result = new ArrayList<>(groups.size());
        for (ChatGroup g : groups) {
            ensureInviteLink(g);
            List<GroupMember> gmList = byGroup.getOrDefault(g.getId(), List.of());
            result.add(buildGroupDto(g, gmList, userMap));
        }
        return result;
    }

    public Map<String, Object> getGroupDetail(Long groupId, Long requesterId) {
        ChatGroup group = groupRepo.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("Group not found"));
        if (requesterId != null && !memberRepo.existsByGroupIdAndUserId(groupId, requesterId)) {
            throw new SecurityException("Not a member of this group");
        }
        ensureInviteLink(group);
        List<GroupMember> members = memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId);
        return buildGroupDto(group, members);
    }

    @Transactional
    public Map<String, Object> addMembers(
            Long groupId,
            Long requesterId,
            Collection<Long> newMemberIds
    ) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        Set<Long> existing = new HashSet<>(memberRepo.findMemberUserIds(groupId));
        LocalDateTime now = LocalDateTime.now();
        List<GroupMember> toAdd = new ArrayList<>();
        if (newMemberIds != null) {
            for (Long uid : newMemberIds) {
                if (uid == null || existing.contains(uid)) continue;
                if (!userRepo.existsById(uid)) continue;
                existing.add(uid);
                GroupMember gm = new GroupMember();
                gm.setGroupId(groupId);
                gm.setUserId(uid);
                gm.setRole(GroupMember.ROLE_MEMBER);
                gm.setJoinedAt(now);
                toAdd.add(gm);
            }
        }
        if (!toAdd.isEmpty()) {
            memberRepo.saveAll(toAdd);
            group.setUpdatedAt(now);
            groupRepo.save(group);
        }
        return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId));
    }

    @Transactional
    public Map<String, Object> joinByInviteLink(String inviteLink, Long userId) {
        if (inviteLink == null || inviteLink.trim().isEmpty() || userId == null) {
            throw new IllegalArgumentException("inviteLink and userId are required");
        }
        String normalized = inviteLink.trim().toUpperCase();
        // Also gracefully accept legacy URL format without ever exposing server URLs back
        if (normalized.contains("/G/")) {
            normalized = normalized.substring(normalized.lastIndexOf("/G/") + 3).trim();
        }
        final String lookup = normalized;
        ChatGroup group = groupRepo.findByInviteLink(lookup)
                .or(() -> groupRepo.findByInviteLink(inviteLink.trim()))
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired group join code"));
        // Auto-upgrade any legacy URL-based invite to pure join code
        if (group.getInviteLink() != null && group.getInviteLink().contains("/")) {
            group.setInviteLink(generateInviteLink());
            groupRepo.save(group);
        }

        // If admin turned OFF adding new members via code, reject immediately!
        if (Boolean.FALSE.equals(group.getAllowCodeJoin())) {
            throw new SecurityException("Admin has disabled adding new members with code.");
        }

        if (memberRepo.existsByGroupIdAndUserId(group.getId(), userId)) {
            return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(group.getId()));
        }

        // Admin approval required by default when joining via code!
        boolean approvalRequired = !Boolean.FALSE.equals(group.getRequireAdminApproval());
        if (approvalRequired) {
            GroupJoinRequest req = joinRequestRepo
                    .findByGroupIdAndUserId(group.getId(), userId)
                    .orElseGet(GroupJoinRequest::new);
            req.setGroupId(group.getId());
            req.setUserId(userId);
            req.setStatus(GroupJoinRequest.STATUS_PENDING);
            req.setRequestedAt(LocalDateTime.now());
            joinRequestRepo.save(req);

            Map<String, Object> pendingRes = new LinkedHashMap<>();
            pendingRes.put("pendingApproval", true);
            pendingRes.put("groupId", group.getId());
            pendingRes.put("groupName", group.getName());
            pendingRes.put("adminIds", getEffectiveAdminIds(group));
            pendingRes.put("message", "Join request sent! Waiting for group admin approval.");
            return pendingRes;
        }

        GroupMember gm = new GroupMember();
        gm.setGroupId(group.getId());
        gm.setUserId(userId);
        gm.setRole(GroupMember.ROLE_MEMBER);
        gm.setJoinedAt(LocalDateTime.now());
        memberRepo.save(gm);
        group.setUpdatedAt(LocalDateTime.now());
        groupRepo.save(group);
        return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(group.getId()));
    }

    public List<Map<String, Object>> getPendingJoinRequests(Long groupId, Long requesterId) {
        requireAdmin(groupId, requesterId);
        List<GroupJoinRequest> requests = joinRequestRepo
                .findByGroupIdAndStatusOrderByRequestedAtAsc(
                        groupId, GroupJoinRequest.STATUS_PENDING
                );
        if (requests.isEmpty()) return List.of();
        Set<Long> uids = requests.stream()
                .map(GroupJoinRequest::getUserId)
                .collect(Collectors.toSet());
        Map<Long, User> userMap = userRepo.findAllById(uids).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        List<Map<String, Object>> out = new ArrayList<>(requests.size());
        for (GroupJoinRequest r : requests) {
            User u = userMap.get(r.getUserId());
            Map<String, Object> dto = new LinkedHashMap<>();
            dto.put("id", r.getId());
            dto.put("groupId", r.getGroupId());
            dto.put("userId", r.getUserId());
            dto.put("status", r.getStatus());
            dto.put("requestedAt", r.getRequestedAt().toString());
            if (u != null) {
                dto.put("username", u.getUsername());
                dto.put("fullName", u.getFullName());
                dto.put("profilePhoto", u.getProfilePhoto());
                dto.put("profilePhotosJson", u.getProfilePhotosJson());
                dto.put("isVerified", Boolean.TRUE.equals(u.getIsVerified()));
            }
            out.add(dto);
        }
        return out;
    }

    @Transactional
    public Map<String, Object> approveJoinRequest(
            Long groupId,
            Long requesterId,
            Long targetUserId
    ) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        if (!memberRepo.existsByGroupIdAndUserId(groupId, targetUserId)) {
            if (!userRepo.existsById(targetUserId)) {
                throw new IllegalArgumentException("User not found");
            }
            GroupMember gm = new GroupMember();
            gm.setGroupId(groupId);
            gm.setUserId(targetUserId);
            gm.setRole(GroupMember.ROLE_MEMBER);
            gm.setJoinedAt(LocalDateTime.now());
            memberRepo.save(gm);
            group.setUpdatedAt(LocalDateTime.now());
            groupRepo.save(group);
        }
        joinRequestRepo.deleteByGroupIdAndUserId(groupId, targetUserId);
        return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId));
    }

    @Transactional
    public Map<String, Object> rejectJoinRequest(
            Long groupId,
            Long requesterId,
            Long targetUserId
    ) {
        requireAdmin(groupId, requesterId);
        joinRequestRepo.deleteByGroupIdAndUserId(groupId, targetUserId);
        return Map.of(
                "rejected", true,
                "groupId", groupId,
                "targetUserId", targetUserId
        );
    }

    @Transactional
    public Map<String, Object> removeMember(
            Long groupId,
            Long requesterId,
            Long targetUserId
    ) {
        ChatGroup group = groupRepo.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("Group not found"));
        boolean isSelf = requesterId != null && requesterId.equals(targetUserId);
        boolean requesterAdmin = isAdmin(group, requesterId);
        if (!isSelf && !requesterAdmin) {
            throw new SecurityException("Only group admin can remove members");
        }

        memberRepo.deleteByGroupIdAndUserId(groupId, targetUserId);
        tempService.cleanupRemovedGroupMember(groupId, targetUserId);

        Set<Long> admins = new LinkedHashSet<>(getEffectiveAdminIds(group));
        admins.remove(targetUserId);

        List<GroupMember> remaining = memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId);
        if (remaining.isEmpty()) {
            tempService.cleanupDeletedGroup(groupId);
            groupRepo.delete(group);
            return Map.of("groupId", groupId, "deleted", true, "members", List.of());
        }

        // If no admins remain, auto-promote the earliest joined member.
        if (admins.isEmpty()) {
            GroupMember nextAdmin = remaining.get(0);
            nextAdmin.setRole(GroupMember.ROLE_ADMIN);
            memberRepo.save(nextAdmin);
            admins.add(nextAdmin.getUserId());
        }
        Long primaryAdmin = admins.iterator().next();
        group.setAdminId(primaryAdmin);
        group.setAdminIdsJson(toJson(new ArrayList<>(admins)));
        group.setUpdatedAt(LocalDateTime.now());
        groupRepo.save(group);

        return buildGroupDto(group, remaining);
    }

    @Transactional
    public Map<String, Object> updateGroup(
            Long groupId,
            Long requesterId,
            String name,
            String description,
            String avatarUrl,
            String avatarPhotosJson,
            Boolean allowCodeJoin,
            Boolean requireAdminApproval
    ) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        if (name != null && !name.trim().isEmpty()) {
            group.setName(name.trim());
        }
        if (description != null) {
            group.setDescription(description.trim());
        }
        if (allowCodeJoin != null) {
            group.setAllowCodeJoin(allowCodeJoin);
        }
        if (requireAdminApproval != null) {
            group.setRequireAdminApproval(requireAdminApproval);
        }
        if (avatarPhotosJson != null || avatarUrl != null) {
            List<String> photos = normalizePhotos(
                    avatarPhotosJson != null ? avatarPhotosJson : group.getAvatarPhotosJson(),
                    avatarUrl
            );
            group.setAvatarPhotosJson(toJson(photos));
            group.setAvatarUrl(photos.isEmpty() ? "" : photos.get(0));
        }
        group.setUpdatedAt(LocalDateTime.now());
        groupRepo.save(group);
        return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId));
    }

    /** Adds a member to `chat_groups.adminIdsJson` and sets their role to ADMIN. */
    @Transactional
    public Map<String, Object> promoteAdmin(
            Long groupId,
            Long requesterId,
            Long targetUserId
    ) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        GroupMember member = memberRepo.findByGroupIdAndUserId(groupId, targetUserId)
                .orElseThrow(() -> new IllegalArgumentException("User is not a member of this group"));

        Set<Long> admins = new LinkedHashSet<>(getEffectiveAdminIds(group));
        admins.add(targetUserId);
        member.setRole(GroupMember.ROLE_ADMIN);
        memberRepo.save(member);

        group.setAdminIdsJson(toJson(new ArrayList<>(admins)));
        group.setUpdatedAt(LocalDateTime.now());
        groupRepo.save(group);
        return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId));
    }

    /** Removes a member from `chat_groups.adminIdsJson` (keeps at least 1 admin). */
    @Transactional
    public Map<String, Object> demoteAdmin(
            Long groupId,
            Long requesterId,
            Long targetUserId
    ) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        Set<Long> admins = new LinkedHashSet<>(getEffectiveAdminIds(group));
        if (admins.size() <= 1 && admins.contains(targetUserId)) {
            throw new IllegalArgumentException("Group must have at least one admin");
        }
        admins.remove(targetUserId);
        memberRepo.findByGroupIdAndUserId(groupId, targetUserId).ifPresent(m -> {
            m.setRole(GroupMember.ROLE_MEMBER);
            memberRepo.save(m);
        });
        if (!admins.contains(group.getAdminId())) {
            group.setAdminId(admins.iterator().next());
        }
        group.setAdminIdsJson(toJson(new ArrayList<>(admins)));
        group.setUpdatedAt(LocalDateTime.now());
        groupRepo.save(group);
        return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId));
    }

    @Transactional
    public Map<String, Object> transferAdmin(
            Long groupId,
            Long requesterId,
            Long newAdminId
    ) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        GroupMember newAdmin = memberRepo.findByGroupIdAndUserId(groupId, newAdminId)
                .orElseThrow(() -> new IllegalArgumentException("User is not a member of this group"));

        newAdmin.setRole(GroupMember.ROLE_ADMIN);
        memberRepo.save(newAdmin);

        Set<Long> admins = new LinkedHashSet<>(getEffectiveAdminIds(group));
        admins.add(newAdminId);
        group.setAdminId(newAdminId);
        group.setAdminIdsJson(toJson(new ArrayList<>(admins)));
        group.setUpdatedAt(LocalDateTime.now());
        groupRepo.save(group);
        return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId));
    }

    /** Generates a fresh join code for the group (admin only; old code stops working). */
    @Transactional
    public Map<String, Object> regenerateJoinCode(Long groupId, Long requesterId) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        group.setInviteLink(generateInviteLink());
        group.setUpdatedAt(LocalDateTime.now());
        groupRepo.save(group);
        return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId));
    }

    @Transactional
    public void deleteGroup(Long groupId, Long requesterId) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        tempService.cleanupDeletedGroup(groupId);
        joinRequestRepo.deleteByGroupId(groupId);
        memberRepo.deleteByGroupId(groupId);
        groupRepo.delete(group);
    }

    @Transactional
    public void touchUpdatedAt(Long groupId) {
        groupRepo.findById(groupId).ifPresent(g -> {
            g.setUpdatedAt(LocalDateTime.now());
            groupRepo.save(g);
        });
    }

    private ChatGroup requireAdmin(Long groupId, Long requesterId) {
        ChatGroup group = groupRepo.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("Group not found"));
        if (!isAdmin(group, requesterId)) {
            throw new SecurityException("Only group admin can perform this action");
        }
        return group;
    }

    private void ensureInviteLink(ChatGroup g) {
        if (g.getInviteLink() == null
                || g.getInviteLink().isBlank()
                || g.getInviteLink().contains("/")
                || g.getInviteLink().toLowerCase().contains("http")) {
            g.setInviteLink(generateInviteLink());
            groupRepo.save(g);
        }
    }

    /** Generates a clean join code ONLY — never exposes the server URL. */
    private String generateInviteLink() {
        String raw = UUID.randomUUID().toString().replace("-", "").toUpperCase();
        return "CNV-" + raw.substring(0, 4) + "-" + raw.substring(4, 8);
    }

    private List<Long> getEffectiveAdminIds(ChatGroup group) {
        Set<Long> ids = new LinkedHashSet<>(parseAdminIds(group.getAdminIdsJson()));
        if (group.getAdminId() != null) ids.add(group.getAdminId());
        return new ArrayList<>(ids);
    }

    private List<Long> parseAdminIds(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<Long> parsed = mapper.readValue(json, new TypeReference<List<Long>>() {});
            return parsed == null ? List.of() : parsed.stream().filter(Objects::nonNull).toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private List<String> normalizePhotos(String json, String primaryUrl) {
        List<String> list = new ArrayList<>();
        if (json != null && !json.isBlank()) {
            try {
                List<String> parsed = mapper.readValue(json, new TypeReference<List<String>>() {});
                if (parsed != null) {
                    for (String s : parsed) {
                        if (s != null && !s.isBlank() && !list.contains(s.trim())) {
                            list.add(s.trim());
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
        if (primaryUrl != null && !primaryUrl.isBlank()) {
            String p = primaryUrl.trim();
            list.remove(p);
            list.add(0, p);
        }
        return list.size() > MAX_GROUP_PHOTOS ? list.subList(0, MAX_GROUP_PHOTOS) : list;
    }

    private String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }

    private Map<String, Object> buildGroupDto(ChatGroup group, List<GroupMember> members) {
        Set<Long> uids = members.stream().map(GroupMember::getUserId).collect(Collectors.toSet());
        Map<Long, User> userMap = userRepo.findAllById(uids).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return buildGroupDto(group, members, userMap);
    }

    private Map<String, Object> buildGroupDto(
            ChatGroup group,
            List<GroupMember> members,
            Map<Long, User> userMap
    ) {
        List<Long> adminIds = getEffectiveAdminIds(group);
        Set<Long> adminSet = new HashSet<>(adminIds);
        List<String> photos = normalizePhotos(group.getAvatarPhotosJson(), group.getAvatarUrl());

        List<Map<String, Object>> memberDtos = new ArrayList<>(members.size());
        for (GroupMember m : members) {
            User u = userMap.get(m.getUserId());
            Map<String, Object> dto = new LinkedHashMap<>();
            dto.put("userId", m.getUserId());
            dto.put("role", adminSet.contains(m.getUserId()) ? GroupMember.ROLE_ADMIN : m.getRole());
            dto.put("joinedAt", m.getJoinedAt().toString());
            if (u != null) {
                dto.put("username", u.getUsername());
                dto.put("fullName", u.getFullName());
                dto.put("profilePhoto", u.getProfilePhoto());
                dto.put("profilePhotosJson", u.getProfilePhotosJson());
                dto.put("isVerified", Boolean.TRUE.equals(u.getIsVerified()));
                dto.put("email", u.getEmail());
                dto.put("userUuid", u.getUserUuid());
            }
            memberDtos.add(dto);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", group.getId());
        out.put("name", group.getName());
        out.put("description", group.getDescription() == null ? "" : group.getDescription());
        out.put("avatarUrl", photos.isEmpty() ? group.getAvatarUrl() : photos.get(0));
        out.put("avatarPhotosJson", toJson(photos));
        out.put("inviteLink", group.getInviteLink());
        out.put("allowCodeJoin", !Boolean.FALSE.equals(group.getAllowCodeJoin()));
        out.put("requireAdminApproval", !Boolean.FALSE.equals(group.getRequireAdminApproval()));
        out.put("pendingRequestCount", joinRequestRepo.countByGroupIdAndStatus(group.getId(), GroupJoinRequest.STATUS_PENDING));
        out.put("adminId", group.getAdminId());
        out.put("adminIds", adminIds);
        out.put("createdAt", group.getCreatedAt().toString());
        out.put("updatedAt", group.getUpdatedAt().toString());
        out.put("memberCount", members.size());
        out.put("members", memberDtos);
        return out;
    }
}

package com.softmax.convo.service;

import com.softmax.convo.model.ChatGroup;
import com.softmax.convo.model.GroupMember;
import com.softmax.convo.model.User;
import com.softmax.convo.repository.ChatGroupRepository;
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

    private final ChatGroupRepository groupRepo;
    private final GroupMemberRepository memberRepo;
    private final UserRepository userRepo;
    private final TempMessageService tempService;

    public GroupService(
            ChatGroupRepository groupRepo,
            GroupMemberRepository memberRepo,
            UserRepository userRepo,
            TempMessageService tempService
    ) {
        this.groupRepo = groupRepo;
        this.memberRepo = memberRepo;
        this.userRepo = userRepo;
        this.tempService = tempService;
    }

    public boolean isMember(Long groupId, Long userId) {
        if (groupId == null || userId == null) return false;
        return memberRepo.existsByGroupIdAndUserId(groupId, userId);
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
            Collection<Long> memberIds
    ) {
        if (adminId == null) throw new IllegalArgumentException("adminId is required");
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Group name is required");
        }

        LocalDateTime now = LocalDateTime.now();
        ChatGroup group = new ChatGroup();
        group.setName(name.trim());
        group.setDescription(description == null ? "" : description.trim());
        group.setAvatarUrl(avatarUrl);
        group.setAdminId(adminId);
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
    public Map<String, Object> removeMember(
            Long groupId,
            Long requesterId,
            Long targetUserId
    ) {
        ChatGroup group = groupRepo.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("Group not found"));
        boolean isSelf = requesterId != null && requesterId.equals(targetUserId);
        boolean isAdmin = requesterId != null && requesterId.equals(group.getAdminId());
        if (!isSelf && !isAdmin) {
            throw new SecurityException("Only group admin can remove members");
        }

        memberRepo.deleteByGroupIdAndUserId(groupId, targetUserId);
        tempService.cleanupRemovedGroupMember(groupId, targetUserId);

        List<GroupMember> remaining = memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId);
        if (remaining.isEmpty()) {
            tempService.cleanupDeletedGroup(groupId);
            groupRepo.delete(group);
            return Map.of("groupId", groupId, "deleted", true, "members", List.of());
        }

        // If admin left, auto-promote the earliest joined remaining member.
        if (group.getAdminId().equals(targetUserId)) {
            GroupMember nextAdmin = remaining.get(0);
            nextAdmin.setRole(GroupMember.ROLE_ADMIN);
            memberRepo.save(nextAdmin);
            group.setAdminId(nextAdmin.getUserId());
        }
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
            String avatarUrl
    ) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        if (name != null && !name.trim().isEmpty()) {
            group.setName(name.trim());
        }
        if (description != null) {
            group.setDescription(description.trim());
        }
        if (avatarUrl != null) {
            group.setAvatarUrl(avatarUrl);
        }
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

        memberRepo.findByGroupIdAndUserId(groupId, requesterId).ifPresent(old -> {
            old.setRole(GroupMember.ROLE_MEMBER);
            memberRepo.save(old);
        });
        newAdmin.setRole(GroupMember.ROLE_ADMIN);
        memberRepo.save(newAdmin);

        group.setAdminId(newAdminId);
        group.setUpdatedAt(LocalDateTime.now());
        groupRepo.save(group);
        return buildGroupDto(group, memberRepo.findByGroupIdOrderByJoinedAtAsc(groupId));
    }

    @Transactional
    public void deleteGroup(Long groupId, Long requesterId) {
        ChatGroup group = requireAdmin(groupId, requesterId);
        tempService.cleanupDeletedGroup(groupId);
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
        if (requesterId == null || !requesterId.equals(group.getAdminId())) {
            throw new SecurityException("Only group admin can perform this action");
        }
        return group;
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
        List<Map<String, Object>> memberDtos = new ArrayList<>(members.size());
        for (GroupMember m : members) {
            User u = userMap.get(m.getUserId());
            Map<String, Object> dto = new LinkedHashMap<>();
            dto.put("userId", m.getUserId());
            dto.put("role", m.getRole());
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
        out.put("avatarUrl", group.getAvatarUrl());
        out.put("adminId", group.getAdminId());
        out.put("createdAt", group.getCreatedAt().toString());
        out.put("updatedAt", group.getUpdatedAt().toString());
        out.put("memberCount", members.size());
        out.put("members", memberDtos);
        return out;
    }
}

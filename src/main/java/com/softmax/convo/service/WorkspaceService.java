package com.softmax.convo.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.softmax.convo.model.User;
import com.softmax.convo.model.Workspace;
import com.softmax.convo.repository.UserRepository;
import com.softmax.convo.repository.WorkspaceRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class WorkspaceService {

    public static final int MAX_PHOTOS = 5;

    private final WorkspaceRepository workspaceRepo;
    private final UserRepository userRepo;
    private final ObjectMapper mapper;

    public WorkspaceService(
            WorkspaceRepository workspaceRepo,
            UserRepository userRepo,
            ObjectMapper mapper
    ) {
        this.workspaceRepo = workspaceRepo;
        this.userRepo = userRepo;
        this.mapper = mapper;
    }

    public boolean isCodeAvailable(String code) {
        if (code == null || code.trim().isEmpty()) return false;
        return !workspaceRepo.existsByWorkspaceCodeIgnoreCase(normalizeCode(code));
    }

    public boolean isAdmin(Long workspaceId, Long userId) {
        if (workspaceId == null || userId == null) return false;
        return workspaceRepo.findById(workspaceId)
                .map(w -> parseAdminIds(w.getAdminIdsJson()).contains(userId))
                .orElse(false);
    }

    public List<Long> getAdminIds(Long workspaceId) {
        if (workspaceId == null) return List.of();
        return workspaceRepo.findById(workspaceId)
                .map(w -> parseAdminIds(w.getAdminIdsJson()))
                .orElse(List.of());
    }

    @Transactional
    public Map<String, Object> createWorkspace(
            Long creatorId,
            String workspaceCode,
            String name,
            String category,
            String location,
            Double latitude,
            Double longitude,
            Boolean isPublic,
            Boolean showOnMap,
            String about,
            String extraInfo,
            String avatarUrl,
            String avatarPhotosJson,
            Collection<Long> extraAdminIds
    ) {
        if (creatorId == null) throw new IllegalArgumentException("creatorId is required");
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Workspace name is required");
        }
        String cleanCode = (workspaceCode == null || workspaceCode.trim().isEmpty())
                ? generateCreatorCode(creatorId, name)
                : normalizeCode(workspaceCode);
        if (workspaceRepo.existsByWorkspaceCodeIgnoreCase(cleanCode)) {
            String base = cleanCode;
            int suffix = 2;
            while (workspaceRepo.existsByWorkspaceCodeIgnoreCase(base + "-" + suffix)) {
                suffix++;
            }
            if (workspaceCode != null && !workspaceCode.trim().isEmpty()) {
                throw new IllegalArgumentException("Workspace ID '" + cleanCode + "' is already taken.");
            }
            cleanCode = base + "-" + suffix;
        }

        Set<Long> admins = new LinkedHashSet<>();
        admins.add(creatorId);
        if (extraAdminIds != null) {
            for (Long id : extraAdminIds) {
                if (id != null && userRepo.existsById(id)) {
                    admins.add(id);
                }
            }
        }

        List<String> photos = normalizePhotos(avatarPhotosJson, avatarUrl);
        LocalDateTime now = LocalDateTime.now();

        Workspace ws = new Workspace();
        ws.setWorkspaceCode(cleanCode);
        ws.setName(name.trim());
        ws.setCategory(category == null ? "" : category.trim());
        ws.setLocation(location == null ? "" : location.trim());
        ws.setLatitude(isValidLat(latitude) ? latitude : null);
        ws.setLongitude(isValidLng(longitude) ? longitude : null);
        boolean pub = isPublic == null || Boolean.TRUE.equals(isPublic);
        ws.setIsPublic(pub);
        ws.setShowOnMap(pub && Boolean.TRUE.equals(showOnMap) && isValidLat(latitude) && isValidLng(longitude));
        ws.setAbout(about == null ? "" : about.trim());
        ws.setExtraInfo(extraInfo == null ? "" : extraInfo.trim());
        ws.setAvatarUrl(photos.isEmpty() ? "" : photos.get(0));
        ws.setAvatarPhotosJson(toJson(photos));
        ws.setAdminIdsJson(toJson(new ArrayList<>(admins)));
        ws.setCreatedBy(creatorId);
        ws.setCreatedAt(now);
        ws.setUpdatedAt(now);

        Workspace saved = workspaceRepo.save(ws);
        return buildDto(saved);
    }

    public List<Map<String, Object>> getWorkspacesForAdmin(Long userId) {
        if (userId == null) return List.of();
        List<Workspace> all = workspaceRepo.findAll();
        List<Workspace> mine = all.stream()
                .filter(w -> parseAdminIds(w.getAdminIdsJson()).contains(userId))
                .sorted(Comparator.comparing(Workspace::getUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        return mine.stream().map(this::buildDto).toList();
    }

    public Map<String, Object> getWorkspaceById(Long id) {
        Workspace ws = workspaceRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Workspace not found"));
        return buildDto(ws);
    }

    public List<Map<String, Object>> getWorkspacesByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        return workspaceRepo.findByIdInOrderByUpdatedAtDesc(ids).stream()
                .map(this::buildDto)
                .toList();
    }

    public List<Map<String, Object>> searchWorkspaces(String keyword) {
        return searchWorkspaces(keyword, null, null, null);
    }

    public List<Map<String, Object>> searchWorkspaces(
            String keyword,
            Double userLat,
            Double userLng,
            Double maxDistanceKm
    ) {
        return searchWorkspaces(keyword, userLat, userLng, maxDistanceKm, false);
    }

    public List<Map<String, Object>> searchWorkspaces(
            String keyword,
            Double userLat,
            Double userLng,
            Double maxDistanceKm,
            boolean mapOnly
    ) {
        String k = keyword == null ? "" : keyword.trim().replaceFirst("^@+", "");
        List<Workspace> raw;
        if (k.isEmpty()) {
            // Public map shows ONLY workspaces that are BOTH public AND opted into showOnMap=true with valid coordinates.
            raw = workspaceRepo.findByIsPublicTrueAndShowOnMapTrueAndLatitudeIsNotNullAndLongitudeIsNotNullOrderByUpdatedAtDesc();
        } else {
            raw = workspaceRepo
                    .findByWorkspaceCodeContainingIgnoreCaseOrNameContainingIgnoreCaseOrCategoryContainingIgnoreCaseOrLocationContainingIgnoreCase(
                            k, k, k, k
                    )
                    .stream()
                    // Private workspaces (isPublic == false) never appear in public search or map!
                    .filter(w -> !Boolean.FALSE.equals(w.getIsPublic()))
                    .toList();
            if (mapOnly) {
                raw = raw.stream()
                        .filter(w -> Boolean.TRUE.equals(w.getShowOnMap())
                                && isValidLat(w.getLatitude())
                                && isValidLng(w.getLongitude()))
                        .toList();
            }
        }
        boolean hasOrigin = isValidLat(userLat) && isValidLng(userLng);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Workspace w : raw) {
            Map<String, Object> dto = buildDto(w);
            if (hasOrigin && isValidLat(w.getLatitude()) && isValidLng(w.getLongitude())) {
                double distKm = haversineKm(userLat, userLng, w.getLatitude(), w.getLongitude());
                if (maxDistanceKm != null && maxDistanceKm > 0 && distKm > maxDistanceKm) {
                    continue;
                }
                dto.put("distanceKm", Math.round(distKm * 100.0) / 100.0);
            }
            out.add(dto);
        }
        if (hasOrigin) {
            out.sort(Comparator.comparingDouble(m -> {
                Object d = m.get("distanceKm");
                return d instanceof Number n ? n.doubleValue() : Double.MAX_VALUE;
            }));
        }
        return out;
    }

    private boolean isValidLat(Double lat) {
        return lat != null && Double.isFinite(lat) && lat >= -90.0 && lat <= 90.0;
    }

    private boolean isValidLng(Double lng) {
        return lng != null && Double.isFinite(lng) && lng >= -180.0 && lng <= 180.0;
    }

    private double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return r * 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    }

    @Transactional
    public Map<String, Object> updateWorkspace(
            Long workspaceId,
            Long requesterId,
            String name,
            String category,
            String location,
            Double latitude,
            Double longitude,
            Boolean isPublic,
            Boolean showOnMap,
            String about,
            String extraInfo,
            String avatarUrl,
            String avatarPhotosJson
    ) {
        Workspace ws = requireAdmin(workspaceId, requesterId);
        if (name != null && !name.trim().isEmpty()) ws.setName(name.trim());
        if (category != null) ws.setCategory(category.trim());
        if (location != null) ws.setLocation(location.trim());
        if (latitude != null && longitude != null) {
            if (isValidLat(latitude) && isValidLng(longitude)) {
                ws.setLatitude(latitude);
                ws.setLongitude(longitude);
            }
        }
        if (isPublic != null) {
            ws.setIsPublic(Boolean.TRUE.equals(isPublic));
            if (!Boolean.TRUE.equals(isPublic)) {
                ws.setShowOnMap(false);
            }
        }
        if (showOnMap != null) {
            boolean pub = !Boolean.FALSE.equals(ws.getIsPublic());
            ws.setShowOnMap(pub && Boolean.TRUE.equals(showOnMap) && isValidLat(ws.getLatitude()) && isValidLng(ws.getLongitude()));
        }
        if (about != null) ws.setAbout(about.trim());
        if (extraInfo != null) ws.setExtraInfo(extraInfo.trim());
        if (avatarPhotosJson != null || avatarUrl != null) {
            List<String> photos = normalizePhotos(
                    avatarPhotosJson != null ? avatarPhotosJson : ws.getAvatarPhotosJson(),
                    avatarUrl
            );
            ws.setAvatarPhotosJson(toJson(photos));
            ws.setAvatarUrl(photos.isEmpty() ? "" : photos.get(0));
        }
        ws.setUpdatedAt(LocalDateTime.now());
        workspaceRepo.save(ws);
        return buildDto(ws);
    }

    @Transactional
    public Map<String, Object> addAdmin(Long workspaceId, Long requesterId, Long targetUserId) {
        Workspace ws = requireAdmin(workspaceId, requesterId);
        if (targetUserId == null || !userRepo.existsById(targetUserId)) {
            throw new IllegalArgumentException("User not found");
        }
        Set<Long> admins = new LinkedHashSet<>(parseAdminIds(ws.getAdminIdsJson()));
        admins.add(targetUserId);
        ws.setAdminIdsJson(toJson(new ArrayList<>(admins)));
        ws.setUpdatedAt(LocalDateTime.now());
        workspaceRepo.save(ws);
        return buildDto(ws);
    }

    @Transactional
    public Map<String, Object> removeAdmin(Long workspaceId, Long requesterId, Long targetUserId) {
        Workspace ws = requireAdmin(workspaceId, requesterId);
        Set<Long> admins = new LinkedHashSet<>(parseAdminIds(ws.getAdminIdsJson()));
        if (admins.size() <= 1 && admins.contains(targetUserId)) {
            throw new IllegalArgumentException("Workspace must have at least one admin.");
        }
        admins.remove(targetUserId);
        ws.setAdminIdsJson(toJson(new ArrayList<>(admins)));
        ws.setUpdatedAt(LocalDateTime.now());
        workspaceRepo.save(ws);
        return buildDto(ws);
    }

    @Transactional
    public void deleteWorkspace(Long workspaceId, Long requesterId) {
        Workspace ws = requireAdmin(workspaceId, requesterId);
        workspaceRepo.delete(ws);
    }

    @Transactional
    public void touchUpdatedAt(Long workspaceId) {
        workspaceRepo.findById(workspaceId).ifPresent(ws -> {
            ws.setUpdatedAt(LocalDateTime.now());
            workspaceRepo.save(ws);
        });
    }

    private Workspace requireAdmin(Long workspaceId, Long requesterId) {
        Workspace ws = workspaceRepo.findById(workspaceId)
                .orElseThrow(() -> new IllegalArgumentException("Workspace not found"));
        if (!parseAdminIds(ws.getAdminIdsJson()).contains(requesterId)) {
            throw new SecurityException("Only workspace admin can perform this action");
        }
        return ws;
    }

    private String generateCreatorCode(Long creatorId, String name) {
        String creatorPart = userRepo.findById(creatorId)
                .map(User::getUsername)
                .filter(u -> u != null && !u.isBlank())
                .map(this::normalizeCode)
                .orElse("U" + creatorId);
        String nameSlug = (name == null ? "WS" : name.trim())
                .replaceAll("[^A-Za-z0-9]+", "-")
                .replaceAll("^-+|-+$", "")
                .toUpperCase();
        if (nameSlug.isEmpty()) nameSlug = "WS";
        if (nameSlug.length() > 28) nameSlug = nameSlug.substring(0, 28).replaceAll("-+$", "");
        String combined = creatorPart + "-" + nameSlug;
        return combined.length() > 58 ? combined.substring(0, 58) : combined;
    }

    private String normalizeCode(String raw) {
        return raw.trim()
                .replaceFirst("^@+", "")
                .replaceAll("[^A-Za-z0-9_\\-]", "_")
                .toUpperCase();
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
        return list.size() > MAX_PHOTOS ? list.subList(0, MAX_PHOTOS) : list;
    }

    private String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }

    private Map<String, Object> buildDto(Workspace ws) {
        List<Long> adminIds = parseAdminIds(ws.getAdminIdsJson());
        Set<Long> fetchIds = new LinkedHashSet<>(adminIds);
        if (ws.getCreatedBy() != null) fetchIds.add(ws.getCreatedBy());
        Map<Long, User> userMap = fetchIds.isEmpty()
                ? Map.of()
                : userRepo.findAllById(fetchIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));

        List<Map<String, Object>> adminDtos = new ArrayList<>();
        for (Long uid : adminIds) {
            User u = userMap.get(uid);
            Map<String, Object> dto = new LinkedHashMap<>();
            dto.put("userId", uid);
            if (u != null) {
                dto.put("username", u.getUsername());
                dto.put("fullName", u.getFullName());
                dto.put("profilePhoto", u.getProfilePhoto());
                dto.put("profilePhotosJson", u.getProfilePhotosJson());
                dto.put("isVerified", Boolean.TRUE.equals(u.getIsVerified()));
            }
            adminDtos.add(dto);
        }

        // Main admin (creator) — visible to ALL users inside Workspace Profile!
        Long mainAdminId = (ws.getCreatedBy() != null && ws.getCreatedBy() > 0)
                ? ws.getCreatedBy()
                : (adminIds.isEmpty() ? null : adminIds.get(0));
        Map<String, Object> mainAdminDto = null;
        if (mainAdminId != null) {
            User mu = userMap.get(mainAdminId);
            mainAdminDto = new LinkedHashMap<>();
            mainAdminDto.put("userId", mainAdminId);
            if (mu != null) {
                mainAdminDto.put("username", mu.getUsername());
                mainAdminDto.put("fullName", mu.getFullName());
                mainAdminDto.put("profilePhoto", mu.getProfilePhoto());
                mainAdminDto.put("profilePhotosJson", mu.getProfilePhotosJson());
                mainAdminDto.put("isVerified", Boolean.TRUE.equals(mu.getIsVerified()));
            }
        }

        List<String> photos = normalizePhotos(ws.getAvatarPhotosJson(), ws.getAvatarUrl());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", ws.getId());
        out.put("workspaceCode", ws.getWorkspaceCode());
        out.put("name", ws.getName());
        out.put("category", ws.getCategory() == null ? "" : ws.getCategory());
        out.put("location", ws.getLocation() == null ? "" : ws.getLocation());
        if (ws.getLatitude() != null) out.put("latitude", ws.getLatitude());
        if (ws.getLongitude() != null) out.put("longitude", ws.getLongitude());
        out.put("isPublic", !Boolean.FALSE.equals(ws.getIsPublic()));
        out.put("showOnMap", !Boolean.FALSE.equals(ws.getIsPublic()) && Boolean.TRUE.equals(ws.getShowOnMap()));
        out.put("about", ws.getAbout() == null ? "" : ws.getAbout());
        out.put("extraInfo", ws.getExtraInfo() == null ? "" : ws.getExtraInfo());
        out.put("avatarUrl", photos.isEmpty() ? "" : photos.get(0));
        out.put("avatarPhotosJson", toJson(photos));
        out.put("adminIds", adminIds);
        out.put("admins", adminDtos);
        if (mainAdminDto != null) out.put("mainAdmin", mainAdminDto);
        out.put("createdBy", ws.getCreatedBy());
        out.put("createdAt", ws.getCreatedAt() == null ? null : ws.getCreatedAt().toString());
        out.put("updatedAt", ws.getUpdatedAt() == null ? null : ws.getUpdatedAt().toString());
        return out;
    }
}

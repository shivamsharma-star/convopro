package com.softmax.convo.service;

import com.softmax.convo.model.ApiTokenTransaction;
import com.softmax.convo.model.DeveloperApiKey;
import com.softmax.convo.model.User;
import com.softmax.convo.repository.ApiTokenTransactionRepository;
import com.softmax.convo.repository.DeveloperApiKeyRepository;
import com.softmax.convo.repository.UserRepository;
import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class DeveloperApiService {

    public static final long COST_MESSAGE = 1L;
    public static final long COST_WORKSPACE_MESSAGE = 1L;
    public static final long COST_CALL_INITIATE = 5L;
    public static final long FREE_TRIAL_TOKENS = 100L;

    public static final Map<String, Map<String, Object>> TOKEN_PACKS;
    static {
        Map<String, Map<String, Object>> packs = new LinkedHashMap<>();
        packs.put("starter", Map.of(
                "id", "starter",
                "name", "Starter Pack",
                "tokens", 5_000L,
                "priceInr", 499,
                "priceUsd", 6,
                "description", "Ideal for websites & small org support widgets."
        ));
        packs.put("growth", Map.of(
                "id", "growth",
                "name", "Growth Pack",
                "tokens", 25_000L,
                "priceInr", 1_999,
                "priceUsd", 24,
                "description", "Great for apps sending transactional Convo messages & calls."
        ));
        packs.put("scale", Map.of(
                "id", "scale",
                "name", "Scale Pack",
                "tokens", 100_000L,
                "priceInr", 5_999,
                "priceUsd", 72,
                "description", "Built for gaming platforms, marketplaces & high-volume WebRTC."
        ));
        packs.put("enterprise", Map.of(
                "id", "enterprise",
                "name", "Enterprise Pack",
                "tokens", 500_000L,
                "priceInr", 19_999,
                "priceUsd", 240,
                "description", "Custom SLA, priority delivery & dedicated workspace routing."
        ));
        TOKEN_PACKS = Collections.unmodifiableMap(packs);
    }

    private final SecureRandom random = new SecureRandom();
    private final DeveloperApiKeyRepository keyRepo;
    private final ApiTokenTransactionRepository txRepo;
    private final UserRepository userRepo;

    public DeveloperApiService(
            DeveloperApiKeyRepository keyRepo,
            ApiTokenTransactionRepository txRepo,
            UserRepository userRepo
    ) {
        this.keyRepo = keyRepo;
        this.txRepo = txRepo;
        this.userRepo = userRepo;
    }

    public List<Map<String, Object>> getPacks() {
        return new ArrayList<>(TOKEN_PACKS.values());
    }

    public static class InsufficientTokensException extends RuntimeException {
        public InsufficientTokensException(String message) {
            super(message);
        }
    }

    @Transactional
    public Map<String, Object> createApiKey(
            Long ownerUserId,
            String ownerConvoId,
            String label,
            Long workspaceId
    ) {
        User owner = resolveUser(ownerUserId, ownerConvoId);
        if (owner == null) {
            throw new IllegalArgumentException("Valid ownerUserId or ownerConvoId is required.");
        }
        String cleanLabel = (label == null || label.trim().isEmpty()) ? "Production API Key" : label.trim();
        byte[] bytes = new byte[20];
        random.nextBytes(bytes);
        String rawSecret = "ck_live_" + toHex(bytes);
        String prefix = rawSecret.substring(0, 16);
        String hash = sha256(rawSecret);

        DeveloperApiKey entity = new DeveloperApiKey();
        entity.setKeyPrefix(prefix);
        entity.setKeyHash(hash);
        entity.setLabel(cleanLabel);
        entity.setOwnerUserId(owner.getId());
        entity.setWorkspaceId(workspaceId);
        entity.setTokenBalance(FREE_TRIAL_TOKENS);
        entity.setTotalUsedTokens(0L);
        entity.setActive(true);
        entity.setCreatedAt(LocalDateTime.now());
        DeveloperApiKey saved = keyRepo.save(entity);

        txRepo.save(new ApiTokenTransaction(
                null,
                saved.getId(),
                "trial",
                FREE_TRIAL_TOKENS,
                FREE_TRIAL_TOKENS,
                "Initial free sandbox trial tokens",
                "signup",
                LocalDateTime.now()
        ));

        Map<String, Object> out = toKeyDto(saved);
        // Raw secret returned ONLY once at creation!
        out.put("apiKey", rawSecret);
        out.put("ownerConvoId", owner.getUsername());
        return out;
    }

    public List<Map<String, Object>> listKeysForOwner(Long ownerUserId, String ownerConvoId) {
        User owner = resolveUser(ownerUserId, ownerConvoId);
        if (owner == null) return List.of();
        return keyRepo.findByOwnerUserIdOrderByCreatedAtDesc(owner.getId()).stream()
                .map(this::toKeyDto)
                .toList();
    }

    @Transactional
    public Map<String, Object> revokeKey(Long keyId, Long ownerUserId, String ownerConvoId) {
        User owner = resolveUser(ownerUserId, ownerConvoId);
        DeveloperApiKey key = keyRepo.findById(keyId)
                .orElseThrow(() -> new IllegalArgumentException("API key not found"));
        if (owner == null || !key.getOwnerUserId().equals(owner.getId())) {
            throw new SecurityException("Not authorized to revoke this API key.");
        }
        key.setActive(false);
        keyRepo.save(key);
        return toKeyDto(key);
    }

    @Transactional
    public Map<String, Object> creditPack(
            Long keyId,
            String packId,
            String paymentRef
    ) {
        DeveloperApiKey key = keyRepo.findById(keyId)
                .orElseThrow(() -> new IllegalArgumentException("API key not found"));
        Map<String, Object> pack = TOKEN_PACKS.get(packId == null ? "" : packId.toLowerCase().trim());
        if (pack == null) {
            throw new IllegalArgumentException("Invalid token pack ID: " + packId);
        }
        long tokens = ((Number) pack.get("tokens")).longValue();
        long newBalance = key.getTokenBalance() + tokens;
        key.setTokenBalance(newBalance);
        keyRepo.save(key);

        txRepo.save(new ApiTokenTransaction(
                null,
                key.getId(),
                pack.get("id").toString(),
                tokens,
                newBalance,
                "Purchased " + pack.get("name"),
                paymentRef == null ? "manual" : paymentRef,
                LocalDateTime.now()
        ));

        return toKeyDto(key);
    }

    public DeveloperApiKey authenticate(String rawApiKey) {
        if (rawApiKey == null || rawApiKey.isBlank()) return null;
        String clean = rawApiKey.trim();
        if (clean.toLowerCase().startsWith("bearer ")) {
            clean = clean.substring(7).trim();
        }
        if (!clean.startsWith("ck_live_")) return null;
        String hash = sha256(clean);
        return keyRepo.findByKeyHashAndActiveTrue(hash).orElse(null);
    }

    @Transactional
    public long consumeTokens(DeveloperApiKey apiKey, long cost, String reason, String referenceId) {
        DeveloperApiKey fresh = keyRepo.findById(apiKey.getId())
                .orElseThrow(() -> new SecurityException("API key invalid"));
        if (!Boolean.TRUE.equals(fresh.getActive())) {
            throw new SecurityException("API key has been revoked.");
        }
        if (cost > 0) {
            if (fresh.getTokenBalance() < cost) {
                throw new InsufficientTokensException(
                        "Insufficient API tokens. Balance: " + fresh.getTokenBalance() + ", required: " + cost
                );
            }
            fresh.setTokenBalance(fresh.getTokenBalance() - cost);
            fresh.setTotalUsedTokens(fresh.getTotalUsedTokens() + cost);
        }
        fresh.setLastUsedAt(LocalDateTime.now());
        keyRepo.save(fresh);

        if (cost > 0) {
            txRepo.save(new ApiTokenTransaction(
                    null,
                    fresh.getId(),
                    null,
                    -cost,
                    fresh.getTokenBalance(),
                    reason,
                    referenceId,
                    LocalDateTime.now()
            ));
        }
        return fresh.getTokenBalance();
    }

    public Map<String, Object> getUsage(DeveloperApiKey apiKey) {
        DeveloperApiKey fresh = keyRepo.findById(apiKey.getId()).orElse(apiKey);
        Map<String, Object> out = toKeyDto(fresh);
        List<Map<String, Object>> history = txRepo.findTop25ByApiKeyIdOrderByCreatedAtDesc(fresh.getId()).stream()
                .map(tx -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", tx.getId());
                    m.put("packName", tx.getPackName());
                    m.put("tokensDelta", tx.getTokensDelta());
                    m.put("balanceAfter", tx.getBalanceAfter());
                    m.put("reason", tx.getReason());
                    m.put("referenceId", tx.getReferenceId());
                    m.put("createdAt", tx.getCreatedAt() == null ? null : tx.getCreatedAt().toString());
                    return m;
                })
                .toList();
        out.put("recentTransactions", history);
        out.put("costs", Map.of(
                "messageSend", COST_MESSAGE,
                "workspaceMessage", COST_WORKSPACE_MESSAGE,
                "callInitiate", COST_CALL_INITIATE,
                "workspaceSearch", 0
        ));
        return out;
    }

    public User resolveUser(Long userId, String convoId) {
        if (userId != null && userId > 0) {
            Optional<User> byId = userRepo.findById(userId);
            if (byId.isPresent()) return byId.get();
        }
        if (convoId != null && !convoId.trim().isEmpty()) {
            String clean = convoId.trim().replaceFirst("^@+", "");
            return userRepo.findByUsername(clean).orElse(null);
        }
        return null;
    }

    private Map<String, Object> toKeyDto(DeveloperApiKey k) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", k.getId());
        m.put("keyPrefix", k.getKeyPrefix() + "...");
        m.put("label", k.getLabel());
        m.put("ownerUserId", k.getOwnerUserId());
        if (k.getWorkspaceId() != null) m.put("workspaceId", k.getWorkspaceId());
        m.put("tokenBalance", k.getTokenBalance());
        m.put("totalUsedTokens", k.getTotalUsedTokens());
        m.put("active", Boolean.TRUE.equals(k.getActive()));
        m.put("createdAt", k.getCreatedAt() == null ? null : k.getCreatedAt().toString());
        m.put("lastUsedAt", k.getLastUsedAt() == null ? null : k.getLastUsedAt().toString());
        return m;
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return toHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}

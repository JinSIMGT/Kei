package com.wrist.deepseek.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** All user preferences live here. API keys are encrypted by {@link SecureStore}. */
public class Settings {
    public static final String DEFAULT_DS_BASE = "https://api.deepseek.com";
    public static final String DEFAULT_DS_MODEL = "deepseek-flash";
    public static final String PROVIDER_DEEPSEEK = "deepseek";
    public static final String PROVIDER_OPENAI = "openai";
    public static final String PROVIDER_SILICONFLOW = "siliconflow";
    public static final String PROVIDER_MOONSHOT = "moonshot";
    public static final String PROVIDER_OPENROUTER = "openrouter";
    public static final String PROVIDER_CUSTOM = "custom";
    public static final String DEFAULT_ASR_ENDPOINT = "https://api.deepseek.com/v1/tools/asr";
    public static final String DEFAULT_ASR_MODEL = "deepseek-asr";
    public static final String SILICONFLOW_ASR_ENDPOINT = "https://api.siliconflow.cn/v1/audio/transcriptions";
    public static final String SILICONFLOW_ASR_MODEL = "TeleAI/TeleSpeechASR";
    private static final String OLD_DEFAULT_ASR_MODEL = "FunAudioLLM/SenseVoiceSmall";

    public static final String ASR_DEEPSEEK = "deepseek";
    public static final String ASR_SILICONFLOW = "siliconflow";
    public static final String ASR_OPENAI = "openai";
    public static final String ASR_GROQ = "groq";
    public static final String ASR_CUSTOM = "custom";
    public static final String THINKING_EFFORT_LOW = "low";
    public static final String THINKING_EFFORT_HIGH = "high";
    public static final String THINKING_EFFORT_MAX = "max";

    private final SharedPreferences p;
    private final SecureStore secrets;

    public Settings(Context context) {
        p = context.getSharedPreferences("watchdeepseek", Context.MODE_PRIVATE);
        secrets = new SecureStore();
        p.edit().remove("privacy_pin").remove("privacy_last_conversation").apply();
        p.edit().remove("side_menu").apply();
        ensureProviderProfiles();
        // Move users who never chose a non-default engine onto DeepSeek's
        // official ASR endpoint. Explicit choices such as XingChen/SenseVoice
        // are left untouched.
        if (!p.getBoolean("asr_default_deepseek", false)) {
            String preset = p.getString("asr_preset", "");
            String model = p.getString("asr_model", "");
            boolean oldDefault = (TextUtils.isEmpty(preset) || "siliconflow".equals(preset))
                    && (TextUtils.isEmpty(model)
                    || OLD_DEFAULT_ASR_MODEL.equals(model.trim())
                    || "SenseVoiceSmall".equals(model.trim())
                    || "TeleAI/TeleSpeechASR".equals(model.trim()));
            SharedPreferences.Editor e = p.edit().putBoolean("asr_default_deepseek", true);
            if (oldDefault) {
                e.putString("asr_endpoint", DEFAULT_ASR_ENDPOINT);
                e.putString("asr_model", DEFAULT_ASR_MODEL);
                e.putString("asr_preset", "deepseek");
            }
            e.apply();
        }
        ensureAsrProfiles();
    }

    private String s(String key, String def) {
        String v = p.getString(key, def);
        return v == null ? def : v;
    }

    public static final class ProviderProfile {
        public final String id;
        public final String name;
        public final String provider;
        public final String base;
        public final String model;
        public final String modelDisplayName;
        public final String apiKey;

        ProviderProfile(String id, String name, String provider, String base,
                        String model, String modelDisplayName, String apiKey) {
            this.id = id;
            this.name = name;
            this.provider = provider;
            this.base = base;
            this.model = model;
            this.modelDisplayName = modelDisplayName;
            this.apiKey = apiKey;
        }
    }

    /** 一套独立的语音识别配置：接口、模型与 Key，可与聊天供应商不同厂商。 */
    public static final class AsrProfile {
        public final String id;
        public final String name;
        public final String type;
        public final String endpoint;
        public final String model;
        public final String apiKey;

        AsrProfile(String id, String name, String type, String endpoint,
                   String model, String apiKey) {
            this.id = id;
            this.name = name;
            this.type = type;
            this.endpoint = endpoint;
            this.model = model;
            this.apiKey = apiKey;
        }

        public boolean isDeepSeek() {
            return ASR_DEEPSEEK.equals(type);
        }
    }

    private void ensureProviderProfiles() {
        String raw = s("provider_profiles_v2", "");
        if (!TextUtils.isEmpty(raw)) {
            try {
                JSONArray arr = new JSONArray(raw);
                if (arr.length() > 0) {
                    if (TextUtils.isEmpty(s("active_provider_profile", ""))) {
                        p.edit().putString("active_provider_profile", arr.optJSONObject(0).optString("id", "")).apply();
                    }
                    return;
                }
            } catch (Throwable ignored) {
            }
        }

        ProviderProfile legacy = new ProviderProfile(
                "deepseek-main",
                "DeepSeek",
                getLegacyProvider(),
                getLegacyBase(),
                getLegacyModel(),
                "",
                getLegacyApiKey());
        saveProviderProfiles(java.util.Collections.singletonList(legacy));
        p.edit().putString("active_provider_profile", legacy.id).apply();
    }

    public List<ProviderProfile> getProviderProfiles() {
        List<ProviderProfile> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(s("provider_profiles_v2", ""));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (TextUtils.isEmpty(id)) continue;
                result.add(new ProviderProfile(
                        id,
                        o.optString("name", "供应商配置"),
                        normalizeProvider(o.optString("provider", PROVIDER_CUSTOM)),
                        o.optString("base", ""),
                        o.optString("model", ""),
                        o.optString("model_display_name", ""),
                        secrets.decrypt(o.optString("key", ""))));
            }
        } catch (Throwable ignored) {
        }
        if (result.isEmpty()) {
            ensureProviderProfiles();
            return getProviderProfiles();
        }
        return result;
    }

    private void saveProviderProfiles(List<ProviderProfile> profiles) {
        JSONArray arr = new JSONArray();
        try {
            for (ProviderProfile profile : profiles) {
                JSONObject o = new JSONObject();
                o.put("id", profile.id);
                o.put("name", profile.name);
                o.put("provider", profile.provider);
                o.put("base", profile.base);
                o.put("model", profile.model);
                o.put("model_display_name", profile.modelDisplayName);
                o.put("key", secrets.encrypt(profile.apiKey));
                arr.put(o);
            }
            p.edit().putString("provider_profiles_v2", arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    public ProviderProfile getActiveProviderProfile() {
        String active = s("active_provider_profile", "");
        for (ProviderProfile profile : getProviderProfiles()) {
            if (profile.id.equals(active)) return profile;
        }
        ProviderProfile first = getProviderProfiles().get(0);
        p.edit().putString("active_provider_profile", first.id).apply();
        return first;
    }

    public String getActiveProviderProfileId() {
        return getActiveProviderProfile().id;
    }

    public String getActiveProviderProfileName() {
        return getActiveProviderProfile().name;
    }

    public void switchProviderProfile(String id) {
        for (ProviderProfile profile : getProviderProfiles()) {
            if (profile.id.equals(id)) {
                p.edit().putString("active_provider_profile", id)
                        .putString("chat_provider", profile.provider)
                        .apply();
                if (!PROVIDER_DEEPSEEK.equals(profile.provider) && isSearchEnabled()) {
                    setSearchEnabled(false);
                }
                return;
            }
        }
    }

    public ProviderProfile createProviderProfile(String name, String provider) {
        String id = "profile-" + UUID.randomUUID().toString();
        String safeName = name == null || name.trim().isEmpty()
                ? getProviderName(provider) : name.trim();
        String normalized = normalizeProvider(provider);
        ProviderProfile profile = new ProviderProfile(
                id, safeName, normalized,
                getDefaultBase(normalized),
                getDefaultModel(normalized), "", "");
        List<ProviderProfile> profiles = new ArrayList<>(getProviderProfiles());
        profiles.add(profile);
        saveProviderProfiles(profiles);
        p.edit().putString("active_provider_profile", id).apply();
        return profile;
    }

    public void renameProviderProfile(String id, String name) {
        updateProviderProfile(id, name, null, null, null, null);
    }

    public boolean deleteProviderProfile(String id) {
        List<ProviderProfile> profiles = getProviderProfiles();
        if (profiles.size() <= 1) return false;
        List<ProviderProfile> updated = new ArrayList<>();
        boolean deleted = false;
        for (ProviderProfile profile : profiles) {
            if (profile.id.equals(id)) deleted = true;
            else updated.add(profile);
        }
        if (!deleted) return false;
        saveProviderProfiles(updated);
        if (id.equals(getActiveProviderProfileId())) {
            p.edit().putString("active_provider_profile", updated.get(0).id).apply();
        }
        return true;
    }

    private void updateProviderProfile(String id, String name, String provider,
                                       String base, String model, String apiKey) {
        updateProviderProfile(id, name, provider, base, model, null, apiKey);
    }

    private void updateProviderProfile(String id, String name, String provider,
                                       String base, String model, String modelDisplayName,
                                       String apiKey) {
        List<ProviderProfile> profiles = getProviderProfiles();
        List<ProviderProfile> updated = new ArrayList<>();
        for (ProviderProfile profile : profiles) {
            if (!profile.id.equals(id)) {
                updated.add(profile);
                continue;
            }
            updated.add(new ProviderProfile(
                    profile.id,
                    name == null ? profile.name : name.trim(),
                    provider == null ? profile.provider : normalizeProvider(provider),
                    base == null ? profile.base : base.trim(),
                    model == null ? profile.model : model.trim(),
                    modelDisplayName != null ? modelDisplayName.trim()
                            : (model != null && !model.trim().equals(profile.model))
                            || (provider != null && !normalizeProvider(provider).equals(profile.provider))
                            ? "" : profile.modelDisplayName,
                    apiKey == null ? profile.apiKey : apiKey.trim()));
        }
        saveProviderProfiles(updated);
    }

    public String getDeepSeekKey() {
        return secrets.decrypt(s("ds_key", ""));
    }

    public void setDeepSeekKey(String value) {
        p.edit().putString("ds_key", secrets.encrypt(value == null ? "" : value.trim())).apply();
    }

    public String getProvider() {
        return getActiveProviderProfile().provider;
    }

    public void setProvider(String provider) {
        provider = normalizeProvider(provider);
        ProviderProfile active = getActiveProviderProfile();
        updateProviderProfile(active.id, null, provider, getDefaultBase(provider),
                getDefaultModel(provider), active.apiKey);
        if (!PROVIDER_DEEPSEEK.equals(provider) && isSearchEnabled()) {
            setSearchEnabled(false);
        }
    }

    public String getProviderName() {
        return getProviderName(getProvider());
    }

    public String getProviderName(String provider) {
        if (PROVIDER_OPENAI.equals(provider)) return "OpenAI";
        if (PROVIDER_SILICONFLOW.equals(provider)) return "硅基流动";
        if (PROVIDER_MOONSHOT.equals(provider)) return "Moonshot";
        if (PROVIDER_OPENROUTER.equals(provider)) return "OpenRouter";
        if (PROVIDER_CUSTOM.equals(provider)) return "自定义";
        return "DeepSeek";
    }

    private String normalizeProvider(String provider) {
        if (PROVIDER_DEEPSEEK.equals(provider)
                || PROVIDER_OPENAI.equals(provider)
                || PROVIDER_SILICONFLOW.equals(provider)
                || PROVIDER_MOONSHOT.equals(provider)
                || PROVIDER_OPENROUTER.equals(provider)
                || PROVIDER_CUSTOM.equals(provider)) return provider;
        return PROVIDER_CUSTOM;
    }

    private String getDefaultBase(String provider) {
        if (PROVIDER_OPENAI.equals(provider)) return "https://api.openai.com/v1";
        if (PROVIDER_SILICONFLOW.equals(provider)) return "https://api.siliconflow.cn/v1";
        if (PROVIDER_MOONSHOT.equals(provider)) return "https://api.moonshot.cn/v1";
        if (PROVIDER_OPENROUTER.equals(provider)) return "https://openrouter.ai/api/v1";
        if (PROVIDER_CUSTOM.equals(provider)) return "";
        return DEFAULT_DS_BASE;
    }

    private String getDefaultModel(String provider) {
        if (PROVIDER_OPENAI.equals(provider)) return "gpt-4o-mini";
        if (PROVIDER_SILICONFLOW.equals(provider)) return "deepseek-ai/DeepSeek-V3";
        if (PROVIDER_MOONSHOT.equals(provider)) return "moonshot-v1-8k";
        if (PROVIDER_OPENROUTER.equals(provider)) return "openai/gpt-4o-mini";
        if (PROVIDER_CUSTOM.equals(provider)) return "";
        return DEFAULT_DS_MODEL;
    }

    private String getLegacyProvider() {
        return normalizeProvider(s("chat_provider", PROVIDER_DEEPSEEK));
    }

    private String getLegacyBase() {
        String provider = getLegacyProvider();
        String v = s("provider_base_" + provider, "").trim();
        if (TextUtils.isEmpty(v)) v = s("ds_base", "").trim();
        return TextUtils.isEmpty(v) ? getDefaultBase(provider) : v;
    }

    private String getLegacyModel() {
        String provider = getLegacyProvider();
        String v = s("provider_model_" + provider, "").trim();
        if (TextUtils.isEmpty(v)) v = s("ds_model", "").trim();
        return TextUtils.isEmpty(v) ? getDefaultModel(provider) : v;
    }

    private String getLegacyApiKey() {
        String provider = getLegacyProvider();
        if (PROVIDER_DEEPSEEK.equals(provider)) return getDeepSeekKey();
        return secrets.decrypt(s("provider_key_" + provider, ""));
    }

    public String getProviderDefaultBase() {
        String provider = getProvider();
        if (PROVIDER_OPENAI.equals(provider)) return "https://api.openai.com/v1";
        if (PROVIDER_SILICONFLOW.equals(provider)) return "https://api.siliconflow.cn/v1";
        if (PROVIDER_MOONSHOT.equals(provider)) return "https://api.moonshot.cn/v1";
        if (PROVIDER_OPENROUTER.equals(provider)) return "https://openrouter.ai/api/v1";
        if (PROVIDER_CUSTOM.equals(provider)) return "https://api.example.com/v1";
        return DEFAULT_DS_BASE;
    }

    public String getProviderDefaultModel() {
        String provider = getProvider();
        if (PROVIDER_OPENAI.equals(provider)) return "gpt-4o-mini";
        if (PROVIDER_SILICONFLOW.equals(provider)) return "deepseek-ai/DeepSeek-V3";
        if (PROVIDER_MOONSHOT.equals(provider)) return "moonshot-v1-8k";
        if (PROVIDER_OPENROUTER.equals(provider)) return "openai/gpt-4o-mini";
        if (PROVIDER_CUSTOM.equals(provider)) return "";
        return DEFAULT_DS_MODEL;
    }

    public String getApiKey() {
        ProviderProfile active = getActiveProviderProfile();
        if (TextUtils.isEmpty(active.apiKey) && PROVIDER_DEEPSEEK.equals(active.provider)) {
            // 早期版本只把 Key 写进 ds_key，档案里是空的；这里回填一次，
            // 让已经配置过的用户不用重新输入。
            String legacy = getDeepSeekKey();
            if (!TextUtils.isEmpty(legacy)) {
                updateProviderProfile(active.id, null, null, null, null, legacy);
                return legacy;
            }
        }
        return active.apiKey;
    }

    public void setApiKey(String value) {
        ProviderProfile active = getActiveProviderProfile();
        updateProviderProfile(active.id, null, null, null, null,
                value == null ? "" : value.trim());
        if (PROVIDER_DEEPSEEK.equals(active.provider)) {
            setDeepSeekKey(value);
        }
    }

    public boolean hasApiKey() {
        return !TextUtils.isEmpty(getApiKey());
    }

    public List<AsrProfile> getAsrProfiles() {
        List<AsrProfile> result = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(s("asr_profiles_v1", ""));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (TextUtils.isEmpty(id)) continue;
                result.add(new AsrProfile(
                        id,
                        o.optString("name", "语音配置"),
                        normalizeAsrType(o.optString("type", ASR_CUSTOM)),
                        o.optString("endpoint", "").trim(),
                        o.optString("model", "").trim(),
                        secrets.decrypt(o.optString("key", ""))));
            }
        } catch (Throwable ignored) {
        }
        if (result.isEmpty()) {
            ensureAsrProfiles();
            return getAsrProfiles();
        }
        return result;
    }

    public AsrProfile getActiveAsrProfile() {
        String active = s("active_asr_profile", "");
        List<AsrProfile> profiles = getAsrProfiles();
        for (AsrProfile profile : profiles) {
            if (profile.id.equals(active)) return profile;
        }
        AsrProfile first = profiles.get(0);
        p.edit().putString("active_asr_profile", first.id).apply();
        return first;
    }

    public String getActiveAsrProfileId() {
        return getActiveAsrProfile().id;
    }

    public String getActiveAsrProfileName() {
        return getActiveAsrProfile().name;
    }

    public void switchAsrProfile(String id) {
        for (AsrProfile profile : getAsrProfiles()) {
            if (profile.id.equals(id)) {
                p.edit().putString("active_asr_profile", id).apply();
                return;
            }
        }
    }

    public AsrProfile createAsrProfile(String name, String type) {
        String normalized = normalizeAsrType(type);
        String safeName = TextUtils.isEmpty(name) || name.trim().isEmpty()
                ? asrProfileName(normalized) : name.trim();
        AsrProfile profile = new AsrProfile(
                "asr-" + UUID.randomUUID().toString(),
                safeName, normalized,
                asrDefaultEndpoint(normalized),
                asrDefaultModel(normalized), "");
        List<AsrProfile> profiles = new ArrayList<>(getAsrProfiles());
        profiles.add(profile);
        writeAsrProfiles(profiles);
        p.edit().putString("active_asr_profile", profile.id).apply();
        return profile;
    }

    public void renameAsrProfile(String id, String name) {
        if (TextUtils.isEmpty(name) || name.trim().isEmpty()) return;
        saveAsrProfile(rebuild(getAsrProfile(id), name.trim(), null, null, null, null));
    }

    public boolean deleteAsrProfile(String id) {
        List<AsrProfile> profiles = getAsrProfiles();
        if (profiles.size() <= 1) return false;
        List<AsrProfile> kept = new ArrayList<>();
        boolean found = false;
        for (AsrProfile profile : profiles) {
            if (profile.id.equals(id)) found = true;
            else kept.add(profile);
        }
        if (!found) return false;
        writeAsrProfiles(kept);
        if (id.equals(s("active_asr_profile", ""))) {
            p.edit().putString("active_asr_profile", kept.get(0).id).apply();
        }
        return true;
    }

    private AsrProfile getAsrProfile(String id) {
        for (AsrProfile profile : getAsrProfiles()) {
            if (profile.id.equals(id)) return profile;
        }
        return null;
    }

    private AsrProfile rebuild(AsrProfile base, String name, String type,
                               String endpoint, String model, String apiKey) {
        if (base == null) return null;
        return new AsrProfile(base.id,
                name == null ? base.name : name,
                type == null ? base.type : normalizeAsrType(type),
                endpoint == null ? base.endpoint : endpoint.trim(),
                model == null ? base.model : model.trim(),
                apiKey == null ? base.apiKey : apiKey.trim());
    }

    private void saveAsrProfile(AsrProfile config) {
        if (config == null) return;
        List<AsrProfile> updated = new ArrayList<>();
        boolean replaced = false;
        for (AsrProfile profile : getAsrProfiles()) {
            if (profile.id.equals(config.id)) {
                updated.add(config);
                replaced = true;
            } else {
                updated.add(profile);
            }
        }
        if (!replaced) updated.add(config);
        writeAsrProfiles(updated);
    }

    private void writeAsrProfiles(List<AsrProfile> profiles) {
        JSONArray arr = new JSONArray();
        try {
            for (AsrProfile profile : profiles) {
                JSONObject o = new JSONObject();
                o.put("id", profile.id);
                o.put("name", profile.name);
                o.put("type", profile.type);
                o.put("endpoint", profile.endpoint);
                o.put("model", profile.model);
                o.put("key", secrets.encrypt(profile.apiKey));
                arr.put(o);
            }
            p.edit().putString("asr_profiles_v1", arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    /** 把旧的单套平铺 ASR 设置迁移成第一个档案。 */
    private void ensureAsrProfiles() {
        if (!TextUtils.isEmpty(s("asr_profiles_v1", ""))) return;
        String type = normalizeAsrType(s("asr_preset", ASR_DEEPSEEK));
        String endpoint = s("asr_endpoint", DEFAULT_ASR_ENDPOINT).trim();
        if (endpoint.isEmpty()) endpoint = DEFAULT_ASR_ENDPOINT;
        if (endpoint.contains("api.deepseek.com/v1/tools/asr")) type = ASR_DEEPSEEK;
        String model = s("asr_model", DEFAULT_ASR_MODEL).trim();
        if (model.isEmpty()) model = asrDefaultModel(type);
        AsrProfile migrated = new AsrProfile("asr-default", asrProfileName(type), type,
                endpoint, model, secrets.decrypt(s("asr_key", "")));
        writeAsrProfiles(java.util.Collections.singletonList(migrated));
        p.edit().putString("active_asr_profile", migrated.id)
                .remove("asr_key").remove("asr_endpoint")
                .remove("asr_model").remove("asr_preset").apply();
    }

    private static String normalizeAsrType(String type) {
        if (ASR_DEEPSEEK.equals(type) || ASR_SILICONFLOW.equals(type)
                || ASR_OPENAI.equals(type) || ASR_GROQ.equals(type)) return type;
        return ASR_CUSTOM;
    }

    private static String asrProfileName(String type) {
        if (ASR_SILICONFLOW.equals(type)) return "硅基流动";
        if (ASR_OPENAI.equals(type)) return "OpenAI Whisper";
        if (ASR_GROQ.equals(type)) return "Groq Whisper";
        if (ASR_CUSTOM.equals(type)) return "自定义 ASR";
        return "DeepSeek 官方 ASR";
    }

    private static String asrDefaultEndpoint(String type) {
        if (ASR_SILICONFLOW.equals(type)) return SILICONFLOW_ASR_ENDPOINT;
        if (ASR_OPENAI.equals(type)) return "https://api.openai.com/v1/audio/transcriptions";
        if (ASR_GROQ.equals(type)) return "https://api.groq.com/openai/v1/audio/transcriptions";
        if (ASR_CUSTOM.equals(type)) return SILICONFLOW_ASR_ENDPOINT;
        return DEFAULT_ASR_ENDPOINT;
    }

    private static String asrDefaultModel(String type) {
        if (ASR_SILICONFLOW.equals(type)) return SILICONFLOW_ASR_MODEL;
        if (ASR_OPENAI.equals(type)) return "whisper-1";
        if (ASR_GROQ.equals(type)) return "whisper-large-v3-turbo";
        if (ASR_CUSTOM.equals(type)) return SILICONFLOW_ASR_MODEL;
        return DEFAULT_ASR_MODEL;
    }

    public String getAsrKey() {
        AsrProfile active = getActiveAsrProfile();
        if (!TextUtils.isEmpty(active.apiKey)) return active.apiKey;
        // 官方 ASR 直接复用聊天的 DeepSeek Key，不必重复填写。
        return active.isDeepSeek() ? getDeepSeekKey() : "";
    }

    public void setAsrKey(String value) {
        AsrProfile active = getActiveAsrProfile();
        saveAsrProfile(rebuild(active, null, null, null, null,
                value == null ? "" : value.trim()));
    }

    public String getDeepSeekBase() {
        return getProviderBase();
    }

    public String getProviderBase() {
        ProviderProfile profile = getActiveProviderProfile();
        String v = profile.base;
        if (TextUtils.isEmpty(v)) v = getDefaultBase(profile.provider);
        while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
        return v;
    }

    public void setDeepSeekBase(String value) {
        setProviderBase(value);
    }

    public void setProviderBase(String value) {
        ProviderProfile active = getActiveProviderProfile();
        updateProviderProfile(active.id, null, null,
                value == null ? "" : value.trim(), null, null);
    }

    /** Accepts either an API root or a full /chat/completions URL. */
    public String getChatEndpoint() {
        String base = getDeepSeekBase();
        if (base.endsWith("/chat/completions")) return base;
        return base + "/chat/completions";
    }

    public String getModelsEndpoint() {
        String base = getDeepSeekBase();
        if (base.endsWith("/chat/completions")) {
            return base.substring(0, base.length() - "/chat/completions".length()) + "/models";
        }
        return base + "/models";
    }

    public String getSearchEndpoint() {
        String base = getDeepSeekBase();
        if (base.endsWith("/v1/tools/search")) return base;
        if (base.endsWith("/chat/completions")) {
            base = base.substring(0, base.length() - "/chat/completions".length());
        }
        if (base.endsWith("/v1")) return base + "/tools/search";
        return base + "/v1/tools/search";
    }

    public boolean isSearchEnabled() {
        return p.getBoolean("web_search", false);
    }

    public void setSearchEnabled(boolean value) {
        p.edit().putBoolean("web_search", value).apply();
    }

    public boolean isAdbAgentEnabled() {
        return p.getBoolean("adb_agent_enabled", false);
    }

    public void setAdbAgentEnabled(boolean value) {
        p.edit().putBoolean("adb_agent_enabled", value).apply();
    }

    public boolean isDeviceContextEnabled() {
        return p.getBoolean("device_context_enabled", true);
    }

    public void setDeviceContextEnabled(boolean value) {
        p.edit().putBoolean("device_context_enabled", value).apply();
    }

    public String getModel() {
        ProviderProfile profile = getActiveProviderProfile();
        String v = profile.model;
        if (TextUtils.isEmpty(v)) v = getDefaultModel(profile.provider);
        if ("deepseek-chat".equals(v) || "deepseek-reasoner".equals(v)
                || "deepseek-v4-flash".equals(v)) v = DEFAULT_DS_MODEL;
        return v;
    }

    public String getModelDisplayName() {
        ProviderProfile profile = getActiveProviderProfile();
        if (!TextUtils.isEmpty(profile.modelDisplayName)) return profile.modelDisplayName;
        return displayModelName(getModel());
    }

    public void setModel(String value) {
        setModel(value, "");
    }

    public void setModel(String value, String displayName) {
        ProviderProfile active = getActiveProviderProfile();
        String model = value == null ? "" : value.trim();
        updateProviderProfile(active.id, null, null, null, model,
                displayName == null ? "" : displayName.trim(), null);
    }

    public static String displayModelName(String modelId) {
        if (TextUtils.isEmpty(modelId)) return "AI";
        String id = modelId.trim();
        String lower = id.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("deepseek-")) {
            return "DeepSeek " + titleWords(id.substring("deepseek-".length()));
        }
        if (lower.startsWith("gpt-")) return "GPT-" + id.substring(4);
        if (lower.startsWith("claude-")) return titleWords(id.replace('-', ' '));
        if (lower.startsWith("gemini-")) return titleWords(id.replace('-', ' '));
        return titleWords(id.replace('/', ' ').replace('_', ' ').replace('-', ' '));
    }

    private static String titleWords(String value) {
        String[] words = value.split("\\s+");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (result.length() > 0) result.append(' ');
            if (word.matches("(?i)v\\d+.*")) {
                result.append(word.toUpperCase(java.util.Locale.ROOT));
            } else if (word.matches("\\d+(?:\\.\\d+)*[a-zA-Z]?")) {
                result.append(word);
            } else if (word.length() <= 3) {
                result.append(word.toUpperCase(java.util.Locale.ROOT));
            } else {
                result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return result.toString();
    }

    public boolean isThinking() {
        return p.getBoolean("thinking", false);
    }

    public void setThinking(boolean value) {
        p.edit().putBoolean("thinking", value).apply();
    }

    public String getThinkingEffort() {
        return normalizeThinkingEffort(s("thinking_effort", THINKING_EFFORT_HIGH));
    }

    public void setThinkingEffort(String value) {
        p.edit().putString("thinking_effort", normalizeThinkingEffort(value)).apply();
    }

    public static String normalizeThinkingEffort(String value) {
        if (THINKING_EFFORT_LOW.equalsIgnoreCase(value)) return THINKING_EFFORT_LOW;
        if (THINKING_EFFORT_MAX.equalsIgnoreCase(value)) return THINKING_EFFORT_MAX;
        return THINKING_EFFORT_HIGH;
    }

    public String getAsrEndpoint() {
        String v = getActiveAsrProfile().endpoint;
        return v.isEmpty() ? DEFAULT_ASR_ENDPOINT : v;
    }

    /** 改接口地址意味着这套配置已不再是预设厂商，类型转为自定义。 */
    public void setAsrEndpoint(String value) {
        AsrProfile active = getActiveAsrProfile();
        String next = value == null ? "" : value.trim();
        String type = active.type;
        if (!next.equals(active.endpoint)) {
            type = matchPresetType(next);
        }
        saveAsrProfile(rebuild(active, null, type, next, active.model, active.apiKey));
    }

    public String getAsrModel() {
        String v = getActiveAsrProfile().model;
        return v.isEmpty() ? asrDefaultModel(getActiveAsrProfile().type) : v;
    }

    public void setAsrModel(String value) {
        AsrProfile active = getActiveAsrProfile();
        saveAsrProfile(rebuild(active, null, null, null,
                value == null ? "" : value.trim(), active.apiKey));
    }

    public String getAsrPreset() {
        return getActiveAsrProfile().type;
    }

    public boolean isDeepSeekAsr() {
        return getActiveAsrProfile().isDeepSeek();
    }

    private static String matchPresetType(String endpoint) {
        if (endpoint.contains("api.deepseek.com")) return ASR_DEEPSEEK;
        if (endpoint.contains("api.siliconflow.cn")) return ASR_SILICONFLOW;
        if (endpoint.contains("api.openai.com")) return ASR_OPENAI;
        if (endpoint.contains("api.groq.com")) return ASR_GROQ;
        return ASR_CUSTOM;
    }

    public void applyAsrPreset(String preset) {
        String type = normalizeAsrType(preset);
        AsrProfile active = getActiveAsrProfile();
        saveAsrProfile(rebuild(active, null, type,
                asrDefaultEndpoint(type), asrDefaultModel(type), active.apiKey));
    }

    public boolean isWhisperMode() {
        return p.getBoolean("whisper_mode", true);
    }

    public void setWhisperMode(boolean value) {
        p.edit().putBoolean("whisper_mode", value).apply();
    }

    public boolean isAutoCorrect() {
        return p.getBoolean("auto_correct", true);
    }

    public void setAutoCorrect(boolean value) {
        p.edit().putBoolean("auto_correct", value).apply();
    }

    public boolean isTtsEnabled() {
        return p.getBoolean("tts", false);
    }

    public void setTtsEnabled(boolean value) {
        p.edit().putBoolean("tts", value).apply();
    }

    public boolean isHapticsEnabled() {
        return p.getBoolean("haptics", true);
    }

    public void setHapticsEnabled(boolean value) {
        p.edit().putBoolean("haptics", value).apply();
    }

    public boolean isCompactPrompt() {
        return p.getBoolean("compact_prompt", true);
    }

    public void setCompactPrompt(boolean value) {
        p.edit().putBoolean("compact_prompt", value).apply();
    }

    public String getCustomPrompt() {
        return s("custom_prompt", "");
    }

    public void setCustomPrompt(String value) {
        p.edit().putString("custom_prompt", value == null ? "" : value.trim()).apply();
    }

    /** Hold-to-talk uses a faster path by default: skip the extra correction round-trip. */
    public String getSubjectMode() {
        return Subject.normalize(p.getString("subject_mode", Subject.AUTO));
    }

    public void setSubjectMode(String value) {
        p.edit().putString("subject_mode", Subject.normalize(value)).apply();
    }

    public boolean isHoldFastVoice() {
        return p.getBoolean("hold_fast", true);
    }

    public void setHoldFastVoice(boolean value) {
        p.edit().putBoolean("hold_fast", value).apply();
    }

    public static final float MIN_UI_SCALE = 0.50f;
    public static final float MAX_UI_SCALE = 1.30f;

    public float getUiScale() {
        float v = p.getFloat("ui_scale", 1f);
        return Math.max(MIN_UI_SCALE, Math.min(MAX_UI_SCALE, v));
    }

    public void setUiScale(float value) {
        p.edit().putFloat("ui_scale", Math.max(MIN_UI_SCALE,
                Math.min(MAX_UI_SCALE, value))).apply();
    }

    public boolean isFullscreenInputEnabled() {
        return p.getBoolean("fullscreen_input", false);
    }

    public void setFullscreenInputEnabled(boolean value) {
        p.edit().putBoolean("fullscreen_input", value).apply();
    }

    public boolean isScaleConfigured() {
        return p.getBoolean("ui_scale_configured", false)
                || p.getBoolean("ui_scale_configured_v2", false)
                || p.getBoolean("ui_scale_configured_v3", false);
    }

    public void setScaleConfigured(boolean value) {
        p.edit().putBoolean("ui_scale_configured_v3", value).apply();
    }

    public boolean isTutorialShown() {
        return p.getBoolean("tutorial_v150", false)
                || p.getBoolean("tutorial_v150_release", false)
                || p.getBoolean("tutorial_v150_final", false)
                || p.getBoolean("tutorial_v150_delivery2", false);
    }

    public void setTutorialShown(boolean value) {
        p.edit().putBoolean("tutorial_v150_delivery2", value).apply();
    }

    public boolean isHoldHintShown() {
        return p.getBoolean("hold_hint_v130", false);
    }

    public void setHoldHintShown(boolean value) {
        p.edit().putBoolean("hold_hint_v130", value).apply();
    }

    public long getLastConversation() {
        return p.getLong("last_conversation", 0);
    }

    public void setLastConversation(long id) {
        p.edit().putLong("last_conversation", id).apply();
    }

    public String getDraft() {
        return s("draft", "");
    }

    public void setDraft(String value) {
        p.edit().putString("draft", value == null ? "" : value).apply();
    }

    public boolean hasDeepSeekKey() {
        return !TextUtils.isEmpty(getDeepSeekKey());
    }

    public boolean hasAsrKey() {
        return !TextUtils.isEmpty(getAsrKey());
    }

    public String keyHint(String key) {
        if (TextUtils.isEmpty(key)) return "未设置";
        if (key.length() <= 8) return "已设置";
        return "已设置 · " + key.substring(key.length() - 4);
    }
}

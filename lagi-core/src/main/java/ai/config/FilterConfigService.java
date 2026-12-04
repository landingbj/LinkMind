package ai.config;

import ai.common.db.HikariDS;
import ai.common.pojo.WordRule;
import ai.common.pojo.WordRules;
import ai.config.pojo.FilterConfig;
import ai.config.pojo.FilterRule;
import ai.config.pojo.FiltersConfig;
import ai.utils.AiGlobal;
import ai.utils.ContinueWordUtil;
import ai.utils.JsonFileLoadUtil;
import ai.utils.PriorityWordUtil;
import ai.utils.SensitiveWordUtil;
import ai.utils.StoppingWordUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import lombok.extern.slf4j.Slf4j;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Slf4j
public class FilterConfigService {
    private static final Callable<Connection> DEFAULT_CONNECTION_FACTORY = new Callable<Connection>() {
        @Override
        public Connection call() throws Exception {
            return HikariDS.getConnection(AiGlobal.DEFAULT_DB);
        }
    };

    private static volatile Callable<Connection> connectionFactory = DEFAULT_CONNECTION_FACTORY;
    private static volatile boolean tableInitialized = false;
    private static final Gson GSON = new Gson();
    private static final Set<String> VALID_FILTER_NAMES = new HashSet<>(
            Arrays.asList("sensitive", "sensitive_input", "priority", "continue", "stopping"));

    private static final String SOURCE_DATABASE = "database";
    private static final String SOURCE_YAML = "lagi.yml";
    private static final String SOURCE_SENSITIVE_WORD = "sensitive_word.json";
    private static final String SOURCE_SENSITIVE_INPUT = "sensitive_input.json";
    private static final String SOURCE_STOPPING_WORD = "stopping_word.json";

    public static final Map<Long, FilterConfig> filterConfigCache = new ConcurrentHashMap<>();
    private static volatile List<FilterConfig> yamlFilterConfigs = Collections.emptyList();

    private FilterConfigService() {
    }

    private static Connection getConnection() throws Exception {
        return connectionFactory.call();
    }

    public static synchronized void initialize(FiltersConfig yamlFilters) {
        ensureTableExists();
        yamlFilterConfigs = markSource(yamlFilters == null ? null : yamlFilters.getItems(), SOURCE_YAML, true);
        loadCacheFromDatabase();
        refreshRuntimeFilters();
    }

    public static List<FilterConfig> list() {
        ensureTableExists();
        loadCacheFromDatabase();
        return visibleFilters();
    }

    public static List<FilterConfig> effectiveList() {
        ensureTableExists();
        loadCacheFromDatabase();
        return resolveEffectiveFilters();
    }

    public static List<FilterConfig> cachedList() {
        List<FilterConfig> result = new ArrayList<>(filterConfigCache.values());
        result.sort((left, right) -> {
            Long leftId = left == null ? null : left.getId();
            Long rightId = right == null ? null : right.getId();
            if (leftId == null && rightId == null) {
                return 0;
            }
            if (leftId == null) {
                return 1;
            }
            if (rightId == null) {
                return -1;
            }
            return leftId.compareTo(rightId);
        });
        return result;
    }

    /**
     * The page must expose every source that can influence filtering. Database
     * entries remain separate so an operator can tell an editable rule from a
     * packaged or deployment configuration rule.
     */
    private static List<FilterConfig> visibleFilters() {
        List<FilterConfig> result = new ArrayList<>();
        result.addAll(copyWithSource(yamlFilterConfigs, SOURCE_YAML, true));
        result.addAll(bundledJsonFilters());

        List<FilterConfig> database = copyWithSource(cachedList(), SOURCE_DATABASE, false);
        markOverriddenDatabaseRules(database, configuredFilters());
        result.addAll(database);
        return result;
    }

    /**
     * Source priority is deployment YAML, packaged defaults, then editable
     * database rules. Duplicate regular expressions are kept only from the
     * first source, so the runtime follows the same precedence shown in UI.
     */
    private static List<FilterConfig> resolveEffectiveFilters() {
        List<FilterConfig> candidates = new ArrayList<>();
        candidates.addAll(copyWithSource(yamlFilterConfigs, SOURCE_YAML, true));
        candidates.addAll(bundledJsonFilters());
        candidates.addAll(copyWithSource(cachedList(), SOURCE_DATABASE, false));

        Map<String, FilterConfig> effective = new LinkedHashMap<>();
        Map<String, Set<String>> seenRules = new LinkedHashMap<>();
        for (FilterConfig candidate : candidates) {
            if (candidate == null || !VALID_FILTER_NAMES.contains(candidate.getName())) {
                continue;
            }
            String name = candidate.getName();
            FilterConfig target = effective.get(name);
            if (target == null) {
                target = new FilterConfig();
                target.setName(name);
                target.setGroups(new ArrayList<FilterRule>());
                effective.put(name, target);
                seenRules.put(name, new LinkedHashSet<String>());
            }
            if (target.getFilterWindowLength() <= 0 && candidate.getFilterWindowLength() > 0) {
                target.setFilterWindowLength(candidate.getFilterWindowLength());
            }

            Set<String> seen = seenRules.get(name);
            if (isSensitiveFilter(name)) {
                for (WordRule wordRule : toWordRuleList(candidate)) {
                    if (wordRule == null || wordRule.getRule() == null || !seen.add(wordRule.getRule())) {
                        continue;
                    }
                    FilterRule group = new FilterRule();
                    group.setLevel(String.valueOf(wordRule.getLevel() == null ? 2 : wordRule.getLevel()));
                    group.setMask(wordRule.getMask());
                    group.setRules(wordRule.getRule());
                    group.setLiteral(true);
                    target.getGroups().add(group);
                }
            } else {
                List<String> accepted = new ArrayList<>();
                for (String rule : convert2List(candidate)) {
                    if (seen.add(rule)) {
                        accepted.add(rule);
                    }
                }
                if (!accepted.isEmpty()) {
                    target.setRules(joinRules(target.getRules(), joinRuleTokens(accepted)));
                }
            }
        }
        return new ArrayList<>(effective.values());
    }

    private static List<FilterConfig> configuredFilters() {
        List<FilterConfig> result = new ArrayList<>();
        result.addAll(copyWithSource(yamlFilterConfigs, SOURCE_YAML, true));
        result.addAll(bundledJsonFilters());
        return result;
    }

    private static List<FilterConfig> bundledJsonFilters() {
        List<FilterConfig> result = new ArrayList<>();
        addJsonWordRules(result, "sensitive", SOURCE_SENSITIVE_WORD,
                JsonFileLoadUtil.readWordLRulesList("/sensitive_word.json", WordRules.class));
        addJsonWordRules(result, "sensitive_input", SOURCE_SENSITIVE_INPUT,
                JsonFileLoadUtil.readWordLRulesList("/sensitive_input.json", WordRules.class));

        List<String> stoppingWords = JsonFileLoadUtil.readWordListJson("/stopping_word.json");
        FilterConfig stopping = new FilterConfig();
        stopping.setName("stopping");
        stopping.setRules(joinRuleTokens(stoppingWords == null ? Collections.<String>emptyList() : stoppingWords));
        stopping.setSource(SOURCE_STOPPING_WORD);
        stopping.setReadOnly(true);
        stopping.setRuleCount(stoppingWords == null ? 0 : stoppingWords.size());
        result.add(stopping);
        return result;
    }

    private static void addJsonWordRules(List<FilterConfig> target, String name, String source, WordRules wordRules) {
        if (wordRules == null || wordRules.getRules() == null || wordRules.getRules().isEmpty()) {
            return;
        }
        FilterConfig config = new FilterConfig();
        config.setName(name);
        config.setSource(source);
        config.setReadOnly(true);
        config.setGroups(new ArrayList<FilterRule>());
        for (WordRule sourceRule : wordRules.getRules()) {
            if (sourceRule == null || sourceRule.getRule() == null || sourceRule.getRule().trim().isEmpty()) {
                continue;
            }
            FilterRule group = new FilterRule();
            group.setLevel(String.valueOf(sourceRule.getLevel() == null ? wordRules.getLevel() : sourceRule.getLevel()));
            group.setMask(sourceRule.getMask() == null ? wordRules.getMask() : sourceRule.getMask());
            group.setRules(sourceRule.getRule());
            group.setType(sourceRule.getType());
            group.setLiteral(true);
            config.getGroups().add(group);
        }
        config.setRuleCount(config.getGroups().size());
        if (!config.getGroups().isEmpty()) {
            target.add(config);
        }
    }

    private static void markOverriddenDatabaseRules(List<FilterConfig> database, List<FilterConfig> configured) {
        Map<String, Set<String>> configuredRules = new LinkedHashMap<>();
        for (FilterConfig config : configured) {
            if (config == null || config.getName() == null) {
                continue;
            }
            Set<String> rules = configuredRules.get(config.getName());
            if (rules == null) {
                rules = new LinkedHashSet<>();
                configuredRules.put(config.getName(), rules);
            }
            rules.addAll(ruleKeys(config));
        }
        for (FilterConfig config : database) {
            List<String> rules = ruleKeys(config);
            int overridden = 0;
            Set<String> configuredForName = configuredRules.get(config.getName());
            if (configuredForName != null) {
                for (String rule : rules) {
                    if (configuredForName.contains(rule)) {
                        overridden++;
                    }
                }
            }
            config.setRuleCount(rules.size());
            config.setOverriddenRuleCount(overridden);
            config.setOverridden(!rules.isEmpty() && overridden == rules.size());
        }
    }

    private static List<String> ruleKeys(FilterConfig config) {
        List<String> rules = new ArrayList<>();
        if (config == null) {
            return rules;
        }
        if (isSensitiveFilter(config.getName())) {
            for (WordRule rule : toWordRuleList(config)) {
                if (rule != null && rule.getRule() != null) {
                    rules.add(rule.getRule());
                }
            }
            return rules;
        }
        return convert2List(config);
    }

    private static boolean isSensitiveFilter(String name) {
        return "sensitive".equals(name) || "sensitive_input".equals(name);
    }

    public static FilterConfig add(FilterConfig config) {
        ensureTableExists();
        validateFilterConfig(config, false);
        String sql = "INSERT INTO lagi_filter_config (name, rules, groups, filter_window_length) VALUES (?, ?, ?, ?)";
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            pstmt.setString(1, config.getName());
            pstmt.setString(2, config.getRules());
            pstmt.setString(3, groupsToJson(config.getGroups()));
            pstmt.setInt(4, config.getFilterWindowLength());
            int rows = pstmt.executeUpdate();
            if (rows == 0) {
                throw new RuntimeException("add filter config affected 0 rows");
            }
            try (ResultSet generatedKeys = pstmt.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    config.setId(generatedKeys.getLong(1));
                }
            }
            loadCacheFromDatabase();
            log.info("add filter config success: id={}, name={}", config.getId(), config.getName());
            return copyFilterConfig(filterConfigCache.get(config.getId()));
        } catch (Exception e) {
            log.error("add filter config failed", e);
            throw new RuntimeException("add filter config failed: " + e.getMessage(), e);
        }
    }

    public static FilterConfig update(FilterConfig config) {
        ensureTableExists();
        validateFilterConfig(config, true);
        String sql = "UPDATE lagi_filter_config SET name = ?, rules = ?, groups = ?, filter_window_length = ?, update_time = datetime('now') WHERE id = ?";
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, config.getName());
            pstmt.setString(2, config.getRules());
            pstmt.setString(3, groupsToJson(config.getGroups()));
            pstmt.setInt(4, config.getFilterWindowLength());
            pstmt.setLong(5, config.getId());
            int rows = pstmt.executeUpdate();
            if (rows == 0) {
                throw new RuntimeException("filter config not found in database: " + config.getId());
            }
            loadCacheFromDatabase();
            log.info("update filter config success: id={}, name={}", config.getId(), config.getName());
            return copyFilterConfig(filterConfigCache.get(config.getId()));
        } catch (Exception e) {
            log.error("update filter config failed", e);
            throw new RuntimeException("update filter config failed: " + e.getMessage(), e);
        }
    }

    public static void delete(Long id) {
        ensureTableExists();
        if (id == null || id <= 0) {
            throw new RuntimeException("filter config id is required");
        }
        String sql = "DELETE FROM lagi_filter_config WHERE id = ?";
        try (Connection conn = getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setLong(1, id);
            int rows = pstmt.executeUpdate();
            if (rows == 0) {
                throw new RuntimeException("filter config not found in database: " + id);
            }
            loadCacheFromDatabase();
            log.info("delete filter config success: id={}", id);
        } catch (Exception e) {
            log.error("delete filter config failed", e);
            throw new RuntimeException("delete filter config failed: " + e.getMessage(), e);
        }
    }

    public static void validateFilterConfig(FilterConfig filterConfig) {
        validateFilterConfig(filterConfig, filterConfig != null && filterConfig.getId() != null);
    }

    private static void validateFilterConfig(FilterConfig filterConfig, boolean requireId) {
        if (filterConfig == null) {
            throw new RuntimeException("filter config is required");
        }
        normalizeFilterConfig(filterConfig);
        if (requireId && (filterConfig.getId() == null || filterConfig.getId() <= 0)) {
            throw new RuntimeException("filter config id is required");
        }
        String name = filterConfig.getName();
        if (name == null || name.trim().isEmpty()) {
            throw new RuntimeException("filter config name is required");
        }
        if (!VALID_FILTER_NAMES.contains(name)) {
            throw new RuntimeException("unsupported filter config name: " + name);
        }
        if ("sensitive".equals(name) || "sensitive_input".equals(name)) {
            validateSensitiveRuleLevels(filterConfig);
            SensitiveWordUtil.validateRules(convert2WordRules(filterConfig));
        } else {
            for (String rule : convert2List(filterConfig)) {
                Pattern.compile(rule);
            }
        }
    }

    private static void validateSensitiveRuleLevels(FilterConfig filterConfig) {
        if (filterConfig.getGroups() == null) {
            return;
        }
        for (FilterRule group : filterConfig.getGroups()) {
            if (group == null || group.getRules() == null || group.getRules().trim().isEmpty()) {
                continue;
            }
            String level = group.getLevel();
            if (!"1".equals(level) && !"2".equals(level) && !"3".equals(level)
                    && !"block".equalsIgnoreCase(level) && !"mask".equalsIgnoreCase(level)
                    && !"erase".equalsIgnoreCase(level)) {
                throw new RuntimeException("sensitive rule level must be 1, 2, or 3");
            }
        }
    }

    public static List<FilterConfig> aggregateFilters(Collection<FilterConfig> filters) {
        Map<String, FilterConfig> aggregated = new LinkedHashMap<>();
        if (filters != null) {
            for (FilterConfig filter : filters) {
                if (filter == null || filter.getName() == null) {
                    continue;
                }
                FilterConfig target = aggregated.get(filter.getName());
                if (target == null) {
                    target = new FilterConfig();
                    target.setName(filter.getName());
                    target.setRules(null);
                    target.setGroups(new ArrayList<>());
                    target.setFilterWindowLength(filter.getFilterWindowLength());
                    aggregated.put(filter.getName(), target);
                }
                if (filter.getGroups() != null && !filter.getGroups().isEmpty()) {
                    target.getGroups().addAll(copyRules(filter.getGroups()));
                }
                if (filter.getRules() != null && !filter.getRules().trim().isEmpty()) {
                    target.setRules(joinRules(target.getRules(), filter.getRules()));
                }
                if (filter.getFilterWindowLength() > 0) {
                    target.setFilterWindowLength(filter.getFilterWindowLength());
                }
            }
        }
        return new ArrayList<>(aggregated.values());
    }

    public static void refreshRuntimeFilters() {
        ensureTableExists();
        loadCacheFromDatabase();
        refreshRuntimeFilters(resolveEffectiveFilters());
    }

    public static void refreshRuntimeFilters(Collection<FilterConfig> filterEntries) {
        List<FilterConfig> filters = aggregateFilters(filterEntries);
        WordRules outputRules = null;
        WordRules inputRules = null;
        int windowLength = -1;
        List<String> priorityRules = new ArrayList<>();
        List<String> continueRules = new ArrayList<>();
        List<String> stoppingRules = new ArrayList<>();
        for (FilterConfig filter : filters) {
            String name = filter.getName();
            if ("sensitive".equals(name)) {
                outputRules = convert2WordRules(filter);
                windowLength = filter.getFilterWindowLength() > 0 ? filter.getFilterWindowLength() : 200;
            } else if ("sensitive_input".equals(name)) {
                inputRules = convert2WordRules(filter);
            } else if ("priority".equals(name)) {
                priorityRules.addAll(convert2List(filter));
            } else if ("continue".equals(name)) {
                continueRules.addAll(convert2List(filter));
            } else if ("stopping".equals(name)) {
                stoppingRules.addAll(convert2List(filter));
            }
        }
        SensitiveWordUtil.reloadRules(outputRules, inputRules, windowLength);
        PriorityWordUtil.reloadWords(priorityRules);
        ContinueWordUtil.reloadWords(continueRules);
        StoppingWordUtil.reloadWords(stoppingRules);
        refreshInMemoryConfiguration(filters);
    }

    private static synchronized void ensureTableExists() {
        if (tableInitialized) {
            return;
        }
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            String sql = "CREATE TABLE IF NOT EXISTS lagi_filter_config (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "name VARCHAR(64) NOT NULL," +
                    "rules TEXT," +
                    "groups TEXT," +
                    "filter_window_length INTEGER DEFAULT 0," +
                    "create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP," +
                    "update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP" +
                    ")";
            stmt.executeUpdate(sql);
            ensureColumn(stmt, "rules", "TEXT");
            ensureColumn(stmt, "groups", "TEXT");
            ensureColumn(stmt, "filter_window_length", "INTEGER DEFAULT 0");
            ensureColumn(stmt, "create_time", "DATETIME");
            ensureColumn(stmt, "update_time", "DATETIME");
            if (hasUniqueIndexOnName(stmt)) {
                rebuildTableWithoutNameUnique(conn);
            }
            tableInitialized = true;
            loadCacheFromDatabase();
        } catch (Exception e) {
            log.error("init lagi_filter_config table failed", e);
            throw new RuntimeException("init filter config table failed: " + e.getMessage(), e);
        }
    }

    private static void ensureColumn(Statement stmt, String columnName, String definition) throws Exception {
        if (getExistingColumns(stmt).contains(columnName)) {
            return;
        }
        stmt.executeUpdate("ALTER TABLE lagi_filter_config ADD COLUMN " + columnName + " " + definition);
        log.info("migrated lagi_filter_config, added column: {}", columnName);
    }

    private static Set<String> getExistingColumns(Statement stmt) throws Exception {
        Set<String> columns = new HashSet<>();
        try (ResultSet rs = stmt.executeQuery("PRAGMA table_info(lagi_filter_config)")) {
            while (rs.next()) {
                columns.add(rs.getString("name"));
            }
        }
        return columns;
    }

    private static boolean hasUniqueIndexOnName(Statement stmt) throws Exception {
        List<String> uniqueIndexNames = new ArrayList<>();
        try (ResultSet indexes = stmt.executeQuery("PRAGMA index_list(lagi_filter_config)")) {
            while (indexes.next()) {
                if (indexes.getInt("unique") != 0) {
                    uniqueIndexNames.add(indexes.getString("name"));
                }
            }
        }
        for (String indexName : uniqueIndexNames) {
            try (ResultSet columns = stmt.executeQuery("PRAGMA index_info(\"" + indexName.replace("\"", "\"\"") + "\")")) {
                int count = 0;
                boolean nameOnly = false;
                while (columns.next()) {
                    count++;
                    if ("name".equalsIgnoreCase(columns.getString("name"))) {
                        nameOnly = true;
                    }
                }
                if (count == 1 && nameOnly) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void rebuildTableWithoutNameUnique(Connection conn) throws Exception {
        log.info("migrating lagi_filter_config: remove UNIQUE constraint from name");
        boolean originalAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("ALTER TABLE lagi_filter_config RENAME TO lagi_filter_config_old");
            stmt.executeUpdate("CREATE TABLE lagi_filter_config (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "name VARCHAR(64) NOT NULL," +
                    "rules TEXT," +
                    "groups TEXT," +
                    "filter_window_length INTEGER DEFAULT 0," +
                    "create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP," +
                    "update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP" +
                    ")");
            stmt.executeUpdate("INSERT INTO lagi_filter_config (id, name, rules, groups, filter_window_length, create_time, update_time) " +
                    "SELECT id, name, rules, groups, filter_window_length, " +
                    "COALESCE(create_time, CURRENT_TIMESTAMP), COALESCE(update_time, CURRENT_TIMESTAMP) " +
                    "FROM lagi_filter_config_old");
            stmt.executeUpdate("DROP TABLE lagi_filter_config_old");
            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(originalAutoCommit);
        }
    }

    private static void loadCacheFromDatabase() {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT id, name, rules, groups, filter_window_length FROM lagi_filter_config ORDER BY id")) {
            filterConfigCache.clear();
            while (rs.next()) {
                FilterConfig config = new FilterConfig();
                config.setId(rs.getLong("id"));
                config.setName(rs.getString("name"));
                config.setRules(rs.getString("rules"));
                config.setGroups(parseGroups(rs.getString("groups")));
                config.setFilterWindowLength(rs.getInt("filter_window_length"));
                filterConfigCache.put(config.getId(), config);
            }
        } catch (Exception e) {
            log.error("load filter config from database failed", e);
            throw new RuntimeException("load filter config failed: " + e.getMessage(), e);
        }
    }

    public static List<FilterConfig> loadFromYamlResource(String yamlName) {
        try (InputStream resourceStream = FilterConfigService.class.getResourceAsStream("/" + yamlName)) {
            if (resourceStream == null) {
                return Collections.emptyList();
            }
            ObjectMapper mapper = new YAMLMapper();
            mapper.setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
            @SuppressWarnings("unchecked")
            Map<String, Object> root = mapper.readValue(new InputStreamReader(resourceStream, StandardCharsets.UTF_8), Map.class);
            return loadFromYamlMap(root);
        } catch (Exception e) {
            log.warn("load filter config from YAML resource failed: {}", yamlName, e);
            return Collections.emptyList();
        }
    }

    public static List<FilterConfig> loadFromYamlMap(Map<String, Object> yamlMap) {
        if (yamlMap == null) {
            return Collections.emptyList();
        }
        Object filtersObj = yamlMap.get("filters");
        Object itemsObj = filtersObj;
        if (filtersObj instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> filtersMap = (Map<String, Object>) filtersObj;
            itemsObj = filtersMap.get("items");
        }
        if (!(itemsObj instanceof List)) {
            return Collections.emptyList();
        }
        List<FilterConfig> result = new ArrayList<>();
        for (Object item : (List<?>) itemsObj) {
            if (!(item instanceof Map)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> filterMap = (Map<String, Object>) item;
            FilterConfig config = mapToFilterConfig(filterMap);
            if (config.getName() != null) {
                result.add(config);
            }
        }
        return result;
    }

    private static FilterConfig mapToFilterConfig(Map<String, Object> filterMap) {
        FilterConfig config = new FilterConfig();
        config.setName(asString(filterMap.get("name")));
        config.setRules(asString(filterMap.get("rules")));
        config.setFilterWindowLength(asInt(filterMap.get("filter_window_length")));

        Object groupsObj = filterMap.get("groups");
        if (groupsObj instanceof List) {
            List<FilterRule> groups = new ArrayList<>();
            for (Object item : (List<?>) groupsObj) {
                if (!(item instanceof Map)) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> groupMap = (Map<String, Object>) item;
                FilterRule rule = new FilterRule();
                rule.setLevel(asString(groupMap.get("level")));
                rule.setRules(asString(groupMap.get("rules")));
                if (groupMap.get("mask") != null) {
                    rule.setMask(asString(groupMap.get("mask")));
                }
                rule.setType(asString(groupMap.get("type")));
                if (groupMap.get("literal") != null) {
                    rule.setLiteral(Boolean.valueOf(String.valueOf(groupMap.get("literal"))));
                }
                groups.add(rule);
            }
            config.setGroups(groups);
        }
        normalizeFilterConfig(config);
        return config;
    }

    private static String groupsToJson(List<FilterRule> groups) {
        if (groups == null || groups.isEmpty()) {
            return null;
        }
        List<Map<String, Object>> groupsList = new ArrayList<>();
        for (FilterRule rule : groups) {
            Map<String, Object> groupMap = new LinkedHashMap<>();
            groupMap.put("level", rule.getLevel());
            groupMap.put("rules", rule.getRules());
            groupMap.put("mask", rule.getMask());
            groupMap.put("type", rule.getType());
            groupMap.put("literal", rule.getLiteral());
            groupsList.add(groupMap);
        }
        return GSON.toJson(groupsList);
    }

    private static List<FilterRule> parseGroups(String groupsJson) {
        List<FilterRule> filterRules = new ArrayList<>();
        if (groupsJson == null || groupsJson.trim().isEmpty()) {
            return filterRules;
        }
        try {
            List<Map<String, Object>> groupsList = GSON.fromJson(groupsJson,
                    new TypeToken<List<Map<String, Object>>>() {
                    }.getType());
            if (groupsList == null) {
                return filterRules;
            }
            for (Map<String, Object> groupMap : groupsList) {
                FilterRule rule = new FilterRule();
                rule.setLevel(asString(groupMap.get("level")));
                rule.setRules(asString(groupMap.get("rules")));
                rule.setMask(asString(groupMap.get("mask")));
                rule.setType(asString(groupMap.get("type")));
                if (groupMap.get("literal") != null) {
                    rule.setLiteral(Boolean.valueOf(String.valueOf(groupMap.get("literal"))));
                }
                filterRules.add(rule);
            }
        } catch (Exception e) {
            log.warn("parse filter groups JSON failed: {}", groupsJson, e);
        }
        return filterRules;
    }

    public static WordRules convert2WordRules(FilterConfig filter) {
        List<WordRule> rules = toWordRuleList(filter);
        if (rules.isEmpty()) {
            return null;
        }
        return WordRules.builder().rules(rules).build();
    }

    private static List<WordRule> toWordRuleList(FilterConfig filter) {
        List<WordRule> rules = new ArrayList<>();
        if (filter == null || filter.getGroups() == null) {
            return rules;
        }
        for (FilterRule group : filter.getGroups()) {
            if (group == null || group.getRules() == null || group.getRules().trim().isEmpty()) {
                continue;
            }
            List<String> tokens = Boolean.TRUE.equals(group.getLiteral())
                    ? Collections.singletonList(group.getRules().trim())
                    : convert2ListRules(group.getRules());
            for (String rule : tokens) {
                if (rule.trim().isEmpty()) {
                    continue;
                }
                rules.add(WordRule.builder()
                        .level(convertLevel(group.getLevel()))
                        .mask(group.getMask())
                        .rule(rule.trim())
                        .build());
            }
        }
        return rules;
    }

    public static List<String> convert2List(FilterConfig filterItem) {
        String rules = filterItem == null ? null : filterItem.getRules();
        if (rules == null || rules.trim().isEmpty()) {
            return new ArrayList<>();
        }
        return convert2ListRules(rules);
    }

    public static List<String> convert2ListRules(String rules) {
        if (rules == null || rules.trim().isEmpty()) {
            return new ArrayList<>();
        }
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean escaping = false;
        for (int i = 0; i < rules.length(); i++) {
            char ch = rules.charAt(i);
            if (escaping) {
                if (isRuleDelimiter(ch) || ch == '\\') {
                    current.append(ch);
                } else {
                    current.append('\\').append(ch);
                }
                escaping = false;
                continue;
            }
            if (ch == '\\') {
                escaping = true;
                continue;
            }
            if (isRuleDelimiter(ch)) {
                addRuleToken(result, current);
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        if (escaping) {
            current.append('\\');
        }
        addRuleToken(result, current);
        return result;
    }

    private static boolean isRuleDelimiter(char ch) {
        return ch == ',' || ch == '，' || ch == '、' || ch == ';' || ch == '；' || ch == '\n' || ch == '\r';
    }

    private static void addRuleToken(List<String> result, StringBuilder token) {
        String value = token.toString().trim();
        if (!value.isEmpty()) {
            result.add(value);
        }
    }

    private static int convertLevel(String level) {
        if (level == null) {
            return 2;
        }
        if ("erase".equalsIgnoreCase(level) || "3".equals(level)) {
            return 3;
        }
        if ("block".equalsIgnoreCase(level) || "1".equals(level)) {
            return 1;
        }
        if ("mask".equalsIgnoreCase(level) || "2".equals(level)) {
            return 2;
        }
        try {
            int levelInt = Integer.parseInt(level);
            return levelInt >= 1 && levelInt <= 3 ? levelInt : 2;
        } catch (NumberFormatException e) {
            return 2;
        }
    }

    private static void refreshInMemoryConfiguration(List<FilterConfig> filters) {
        if (ContextLoader.configuration == null) {
            return;
        }
        FiltersConfig filtersConfig = ContextLoader.configuration.getFilters();
        if (filtersConfig == null) {
            filtersConfig = new FiltersConfig();
            ContextLoader.configuration.setFilters(filtersConfig);
        }
        filtersConfig.setItems(filters);
    }

    private static void normalizeFilterConfig(FilterConfig filterConfig) {
        if (filterConfig == null) {
            return;
        }
        filterConfig.setName(trimToNull(filterConfig.getName()));
        filterConfig.setRules(trimToNull(filterConfig.getRules()));
        if (filterConfig.getGroups() == null) {
            return;
        }
        List<FilterRule> normalizedGroups = new ArrayList<>();
        for (FilterRule group : filterConfig.getGroups()) {
            if (group == null) {
                continue;
            }
            group.setLevel(trimToNull(group.getLevel()));
            group.setRules(trimToNull(group.getRules()));
            group.setMask(trimToNull(group.getMask()));
            if (group.getLevel() != null || group.getRules() != null || group.getMask() != null) {
                normalizedGroups.add(group);
            }
        }
        filterConfig.setGroups(normalizedGroups.isEmpty() ? null : normalizedGroups);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String joinRules(String current, String next) {
        if (current == null || current.trim().isEmpty()) {
            return next;
        }
        if (next == null || next.trim().isEmpty()) {
            return current;
        }
        return current + "," + next;
    }

    private static String joinRuleTokens(List<String> rules) {
        List<String> escaped = new ArrayList<>();
        for (String rule : rules) {
            if (rule == null || rule.trim().isEmpty()) {
                continue;
            }
            StringBuilder value = new StringBuilder();
            for (int i = 0; i < rule.length(); i++) {
                char ch = rule.charAt(i);
                if (isRuleDelimiter(ch)) {
                    value.append('\\');
                }
                value.append(ch);
            }
            escaped.add(value.toString());
        }
        return String.join(",", escaped);
    }

    private static List<FilterRule> copyRules(List<FilterRule> sourceRules) {
        if (sourceRules == null) {
            return new ArrayList<>();
        }
        List<FilterRule> copied = new ArrayList<>();
        for (FilterRule sourceRule : sourceRules) {
            if (sourceRule == null) {
                continue;
            }
            FilterRule rule = new FilterRule();
            rule.setLevel(sourceRule.getLevel());
            rule.setMask(sourceRule.getMask());
            rule.setRules(sourceRule.getRules());
            rule.setType(sourceRule.getType());
            rule.setLiteral(sourceRule.getLiteral());
            copied.add(rule);
        }
        return copied;
    }

    private static FilterConfig copyFilterConfig(FilterConfig source) {
        if (source == null) {
            return null;
        }
        FilterConfig copy = new FilterConfig();
        copy.setId(source.getId());
        copy.setName(source.getName());
        copy.setRules(source.getRules());
        copy.setFilterWindowLength(source.getFilterWindowLength());
        copy.setGroups(copyRules(source.getGroups()));
        copy.setSource(source.getSource());
        copy.setReadOnly(source.getReadOnly());
        copy.setOverridden(source.getOverridden());
        copy.setOverriddenRuleCount(source.getOverriddenRuleCount());
        copy.setRuleCount(source.getRuleCount());
        return copy;
    }

    private static List<FilterConfig> markSource(List<FilterConfig> filters, String source, boolean readOnly) {
        return copyWithSource(filters, source, readOnly);
    }

    private static List<FilterConfig> copyWithSource(List<FilterConfig> filters, String source, boolean readOnly) {
        List<FilterConfig> result = new ArrayList<>();
        if (filters == null) {
            return result;
        }
        for (FilterConfig filter : filters) {
            FilterConfig copy = copyFilterConfig(filter);
            if (copy == null) {
                continue;
            }
            copy.setSource(source);
            copy.setReadOnly(readOnly);
            copy.setOverridden(false);
            copy.setOverriddenRuleCount(0);
            copy.setRuleCount(ruleKeys(copy).size());
            result.add(copy);
        }
        return result;
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static int asInt(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static synchronized void setConnectionFactoryForTests(Callable<Connection> factory) {
        connectionFactory = factory == null ? DEFAULT_CONNECTION_FACTORY : factory;
        tableInitialized = false;
        filterConfigCache.clear();
    }

    public static synchronized void resetForTests() {
        connectionFactory = DEFAULT_CONNECTION_FACTORY;
        tableInitialized = false;
        filterConfigCache.clear();
        yamlFilterConfigs = Collections.emptyList();
    }
}

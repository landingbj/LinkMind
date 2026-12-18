package ai.vector.impl;

import ai.common.pojo.VectorStoreConfig;
import ai.embedding.Embeddings;
import ai.vector.pojo.*;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** Chroma HTTP v2 adapter. The configured category identifies a collection in the default database. */
public class ChromaV2VectorStore extends BaseVectorStore {
    private static final String DEFAULT_TENANT = "default_tenant";
    private static final String DEFAULT_DATABASE = "default_database";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final int TIMEOUT_SECONDS = 180;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build();
    private final Embeddings embeddingFunction;
    private final Map<String, Object> colMetadata;
    private final Map<String, String> collectionIdCache = new ConcurrentHashMap<>();
    private final HttpUrl tenantsUrl;
    private final HttpUrl databasesUrl;
    private final HttpUrl collectionsUrl;
    private volatile boolean tenantAndDatabaseReady;

    static {
        OBJECT_MAPPER.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        OBJECT_MAPPER.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    public ChromaV2VectorStore(VectorStoreConfig config, Embeddings embeddingFunction) {
        this.config = config;
        this.embeddingFunction = embeddingFunction;
        this.colMetadata = new LinkedHashMap<>();
        this.colMetadata.put("hnsw:space", config.getMetric());
        this.colMetadata.put("embedding_function", embeddingFunction.getClass().getName());
        this.tenantsUrl = HttpUrl.get(config.getUrl()).newBuilder().addPathSegments("api/v2/tenants").build();
        this.databasesUrl = tenantsUrl.newBuilder().addPathSegment(DEFAULT_TENANT).addPathSegment("databases").build();
        this.collectionsUrl = databasesUrl.newBuilder().addPathSegment(DEFAULT_DATABASE).addPathSegment("collections").build();
    }

    @Override
    public void upsert(List<UpsertRecord> upsertRecords) {
        upsert(upsertRecords, this.config.getDefaultCategory());
    }

    @Override
    public void upsert(List<UpsertRecord> upsertRecords, String category) {
        if (upsertRecords == null || upsertRecords.isEmpty()) {
            return;
        }
        List<String> documents = new ArrayList<>();
        List<Map<String, Object>> metadatas = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (UpsertRecord upsertRecord : upsertRecords) {
            documents.add(upsertRecord.getDocument());
            metadatas.add(toObjectMap(upsertRecord.getMetadata()));
            ids.add(upsertRecord.getId());
        }
        List<List<Float>> embeddings = this.embeddingFunction.createEmbedding(documents);
        ChromaAddRequest request = ChromaAddRequest.builder()
                .ids(ids)
                .documents(documents)
                .metadatas(metadatas)
                .embeddings(embeddings)
                .build();
        postCollectionAction(category, "upsert", request);
    }

    @Override
    public List<IndexRecord> query(QueryCondition queryCondition) {
        return query(queryCondition, queryCondition.getCategory());
    }

    @Override
    public List<IndexRecord> query(QueryCondition queryCondition, String category) {
        List<String> texts = hasText(queryCondition.getText())
                ? Collections.singletonList(queryCondition.getText()) : Collections.emptyList();
        List<List<IndexRecord>> rows = query(MultiQueryCondition.builder()
                .category(category).texts(texts).where(queryCondition.getWhere())
                .whereDocument(queryCondition.getWhereDocument()).n(queryCondition.getN()).build());
        return rows.isEmpty() ? Collections.emptyList() : rows.get(0);
    }

    @Override
    public List<List<IndexRecord>> query(MultiQueryCondition queryCondition) {
        String category = queryCondition.getCategory();
        List<String> texts = queryCondition.getTexts();
        if (texts == null || texts.isEmpty()) {
            GetEmbedding getEmbedding = GetEmbedding.builder()
                    .category(category)
                    .where(queryCondition.getWhere())
                    .limit(queryCondition.getN())
                    .offset(0)
                    .whereDocument(queryCondition.getWhereDocument())
                    .build();
            return Collections.singletonList(get(getEmbedding));
        }
        List<List<Float>> queryEmbeddings = this.embeddingFunction.createEmbedding(texts);
        ChromaQueryRequest request = ChromaQueryRequest.builder()
                .where(filter(queryCondition.getWhere()))
                .whereDocument(filter(queryCondition.getWhereDocument()))
                .queryEmbeddings(queryEmbeddings)
                .nResults(queryCondition.getN())
                .build();
        String json = postCollectionAction(category, "query", request);
        return parseQueryRecords(readTree(json), texts.size());
    }

    @Override
    public List<IndexRecord> fetch(List<String> ids) {
        return fetch(ids, this.config.getDefaultCategory());
    }

    @Override
    public List<IndexRecord> fetch(List<String> ids, String category) {
        GetEmbedding getEmbedding = GetEmbedding.builder()
                .category(category)
                .ids(ids)
                .build();
        return get(getEmbedding);
    }

    @Override
    public List<IndexRecord> fetch(Map<String, String> where) {
        return fetch(where, this.config.getDefaultCategory());
    }

    @Override
    public List<IndexRecord> fetch(Map<String, String> where, String category) {
        GetEmbedding getEmbedding = GetEmbedding.builder()
                .category(category)
                .where(toObjectMap(where))
                .build();
        return get(getEmbedding);
    }

    @Override
    public List<IndexRecord> fetch(int limit, int offset, String category) {
        GetEmbedding getEmbedding = GetEmbedding.builder()
                .category(category)
                .limit(limit)
                .offset(offset)
                .build();
        return get(getEmbedding);
    }

    @Override
    public void delete(List<String> ids) {
        delete(ids, this.config.getDefaultCategory());
    }

    @Override
    public void delete(List<String> ids, String category) {
        DeleteEmbedding deleteEmbedding = DeleteEmbedding.builder()
                .ids(ids)
                .category(category)
                .build();
        delete(deleteEmbedding);
    }

    @Override
    public void deleteWhere(List<Map<String, String>> whereList) {
        deleteWhere(whereList, this.config.getDefaultCategory());
    }

    @Override
    public void deleteWhere(List<Map<String, String>> whereList, String category) {
        if (whereList == null || whereList.isEmpty()) {
            return;
        }
        for (Map<String, String> where : whereList) {
            DeleteEmbedding deleteEmbedding = DeleteEmbedding.builder()
                    .category(category)
                    .where(toObjectMap(where))
                    .build();
            delete(deleteEmbedding);
        }
    }

    @Override
    public List<IndexRecord> get(GetEmbedding getEmbedding) {
        GetEmbedding request = GetEmbedding.builder()
                .ids(getEmbedding.getIds())
                .where(filter(getEmbedding.getWhere()))
                .whereDocument(filter(getEmbedding.getWhereDocument()))
                .limit(getEmbedding.getLimit())
                .offset(getEmbedding.getOffset())
                .include(getEmbedding.getInclude())
                .build();
        return parseGetRecords(postCollectionAction(getEmbedding.getCategory(), "get", request));
    }

    @Override
    public void add(AddEmbedding addEmbedding) {
        if (addEmbedding.getData() == null || addEmbedding.getData().isEmpty()) {
            return;
        }
        ChromaAddRequest request = ChromaAddRequest.builder()
                .ids(new ArrayList<>()).documents(new ArrayList<>())
                .metadatas(new ArrayList<>()).embeddings(new ArrayList<>()).build();
        for (AddEmbedding.AddEmbeddingData data : addEmbedding.getData()) {
            if (!hasText(data.getId())) {
                data.setId(UUID.randomUUID().toString().replace("-", ""));
            }
            request.getIds().add(data.getId());
            request.getDocuments().add(data.getDocument());
            request.getMetadatas().add(data.getMetadata());
            request.getEmbeddings().add(resolveEmbedding(data.getEmbedding(), data.getDocument()));
        }
        postCollectionAction(addEmbedding.getCategory(), "add", request);
    }

    @Override
    public void update(UpdateEmbedding updateEmbedding) {
        if (updateEmbedding.getData() == null || updateEmbedding.getData().isEmpty()) {
            return;
        }
        ChromaUpdateRequest request = ChromaUpdateRequest.builder()
                .ids(new ArrayList<>()).documents(new ArrayList<>())
                .metadatas(new ArrayList<>()).embeddings(new ArrayList<>()).build();
        for (UpdateEmbedding.UpdateEmbeddingData data : updateEmbedding.getData()) {
            request.getIds().add(data.getId());
            request.getDocuments().add(data.getDocument());
            request.getMetadatas().add(data.getMetadata());
            request.getEmbeddings().add(resolveEmbedding(data.getEmbedding(), data.getDocument()));
        }
        postCollectionAction(updateEmbedding.getCategory(), "update", request);
    }

    private List<Float> resolveEmbedding(List<Float> embedding, String document) {
        if ((embedding == null || embedding.isEmpty()) && hasText(document)) {
            List<List<Float>> embeddings = embeddingFunction.createEmbedding(Collections.singletonList(document));
            if (embeddings != null && !embeddings.isEmpty()) {
                return embeddings.get(0);
            }
        }
        return embedding;
    }

    @Override
    public void delete(DeleteEmbedding deleteEmbedding) {
        Map<String, Object> where = filter(deleteEmbedding.getWhere());
        Map<String, Object> whereDocument = filter(deleteEmbedding.getWhereDocument());
        if ((deleteEmbedding.getIds() == null || deleteEmbedding.getIds().isEmpty())
                && where == null && whereDocument == null) {
            throw new IllegalArgumentException("Chroma delete requires ids or a filter");
        }
        DeleteEmbedding request = DeleteEmbedding.builder()
                .ids(deleteEmbedding.getIds())
                .where(where)
                .whereDocument(whereDocument)
                .build();
        postCollectionAction(deleteEmbedding.getCategory(), "delete", request);
    }

    @Override
    public void deleteCollection(String category) {
        // As in V1, dropping an entire collection requires its explicit name. OkHttp
        // also interprets "." and ".." as path navigation, not collection names.
        if (!hasText(category) || ".".equals(category) || "..".equals(category)) {
            throw new IllegalArgumentException("Deleting a collection requires an explicit category");
        }
        ensureTenantAndDatabase();
        try {
            HttpUrl url = collectionsUrl.newBuilder().addPathSegment(category).build();
            execute(new Request.Builder().url(url).delete());
        } catch (ChromaHttpException e) {
            if (e.getStatusCode() != 404) {
                throw e;
            }
        }
        collectionIdCache.remove(category);
    }

    @Override
    public List<VectorCollection> listCollections() {
        List<VectorCollection> result = new ArrayList<>();
        for (JsonNode node : listCollectionNodes()) {
            String name = readText(node, "name", "collection_name");
            String id = readText(node, "id", "collection_id", "uuid");
            if (!hasText(name) || !hasText(id)) {
                continue;
            }
            collectionIdCache.put(name, id);
            JsonNode count = unwrapDataNode(readTree(getJson(recordUrl(id, "count"))));
            result.add(VectorCollection.builder().category(name)
                    .vectorCount(count.isObject() ? count.path("count").asInt() : count.asInt()).build());
        }
        return result;
    }

    private JsonNode listCollectionNodes() {
        ensureTenantAndDatabase();
        JsonNode root = unwrapDataNode(readTree(getJson(collectionsUrl)));
        return root.isArray() ? root : root.path("collections");
    }

    private String postCollectionAction(String category, String action, Object payload) {
        String name = resolveCategory(category);
        String json = toJson(payload);
        for (int attempt = 0; ; attempt++) {
            ensureTenantAndDatabase();
            try {
                String id = collectionIdCache.computeIfAbsent(name, this::createOrGetCollection);
                return postJson(recordUrl(id, action), json);
            } catch (ChromaHttpException e) {
                if (e.getStatusCode() != 404 || attempt != 0) {
                    throw e;
                }
                // The collection or its database may have been recreated outside this process.
                resetTenantAndCollectionState();
            }
        }
    }

    private HttpUrl recordUrl(String collectionId, String action) {
        return collectionsUrl.newBuilder().addPathSegment(collectionId).addPathSegment(action).build();
    }

    private String createOrGetCollection(String name) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("name", name);
        request.put("get_or_create", true);
        request.put("metadata", colMetadata);
        JsonNode root = unwrapDataNode(readTree(postJson(collectionsUrl, toJson(request))));
        String id = readText(root, "id", "collection_id", "uuid");
        if (!hasText(id)) {
            throw new IllegalStateException("Chroma response missing collection ID for " + name);
        }
        return id;
    }

    private void ensureTenantAndDatabase() {
        if (tenantAndDatabaseReady) {
            return;
        }
        synchronized (this) {
            if (!tenantAndDatabaseReady) {
                ensureExists(tenantsUrl, DEFAULT_TENANT);
                ensureExists(databasesUrl, DEFAULT_DATABASE);
                tenantAndDatabaseReady = true;
            }
        }
    }

    private void ensureExists(HttpUrl parent, String name) {
        HttpUrl resource = parent.newBuilder().addPathSegment(name).build();
        try {
            getJson(resource);
            return;
        } catch (ChromaHttpException e) {
            if (e.getStatusCode() != 404) {
                throw e;
            }
        }
        try {
            postJson(parent, toJson(Collections.singletonMap("name", name)));
        } catch (ChromaHttpException e) {
            if (e.getStatusCode() != 409) {
                throw e;
            }
            // Another instance may have created the same resource after the initial 404.
            getJson(resource);
        }
    }

    private synchronized void resetTenantAndCollectionState() {
        tenantAndDatabaseReady = false;
        collectionIdCache.clear();
    }

    private JsonNode unwrapDataNode(JsonNode root) {
        if (root != null && root.isObject()) {
            JsonNode data = root.path("data");
            if (!data.isMissingNode() && !data.isNull()) {
                return data;
            }
        }
        return root;
    }

    private List<IndexRecord> parseGetRecords(String json) {
        try {
            JsonNode root = unwrapDataNode(readTree(json));
            GetResult result = OBJECT_MAPPER.treeToValue(root, GetResult.class);
            return toIndexRecords(result);
        } catch (IOException e) {
            throw new RuntimeException("Failed to parse Chroma v2 get response", e);
        }
    }

    private List<List<IndexRecord>> parseQueryRecords(JsonNode root, int queryCount) {
        root = unwrapDataNode(root);
        JsonNode ids = root.path("ids");
        JsonNode documents = root.path("documents");
        JsonNode metadatas = root.path("metadatas");
        JsonNode distances = root.path("distances");
        boolean nested = ids.path(0).isArray();
        List<List<IndexRecord>> rows = new ArrayList<>(queryCount);
        for (int i = 0; i < queryCount; i++) {
            List<IndexRecord> records = new ArrayList<>();
            rows.add(records);
            // Older servers may return a flat result for a single query.
            JsonNode row = nested ? ids.path(i) : ids;
            if (row.isArray() && (nested || i == 0)) {
                for (int j = 0; j < row.size(); j++) {
                    records.add(buildQueryIndexRecord(ids, documents, metadatas, distances, i, j, nested));
                }
            }
        }
        return rows;
    }

    private IndexRecord buildQueryIndexRecord(JsonNode ids, JsonNode docs, JsonNode metadatas, JsonNode distances,
                                              int outer, int inner, boolean nested) {
        JsonNode id = item(ids, outer, inner, nested);
        JsonNode doc = item(docs, outer, inner, nested);
        JsonNode metadata = item(metadatas, outer, inner, nested);
        JsonNode distance = item(distances, outer, inner, nested);
        return IndexRecord.builder()
                .id(id.asText(null))
                .document(doc.asText(null))
                .metadata(metadata.isObject() ? OBJECT_MAPPER.convertValue(metadata, Map.class) : Collections.emptyMap())
                .distance(distance.isNumber() ? distance.floatValue() : null)
                .build();
    }

    private JsonNode item(JsonNode values, int row, int index, boolean nested) {
        return (nested ? values.path(row) : values).path(index);
    }

    private List<IndexRecord> toIndexRecords(GetResult result) {
        List<IndexRecord> records = new ArrayList<>();
        if (result == null || result.getIds() == null) {
            return records;
        }
        for (int i = 0; i < result.getIds().size(); i++) {
            Map<String, Object> metadata = getListItem(result.getMetadatas(), i);
            records.add(IndexRecord.builder()
                    .id(result.getIds().get(i))
                    .document(getListItem(result.getDocuments(), i))
                    .metadata(metadata == null ? Collections.emptyMap() : metadata)
                    .embeddings(getListItem(result.getEmbeddings(), i))
                    .build());
        }
        return records;
    }

    private <T> T getListItem(List<T> values, int index) {
        if (values == null || index >= values.size()) {
            return null;
        }
        return values.get(index);
    }

    private String getJson(HttpUrl url) {
        return execute(new Request.Builder().url(url).get());
    }

    private String postJson(HttpUrl url, String json) {
        return execute(new Request.Builder().url(url).post(RequestBody.create(json, JSON)));
    }

    private String execute(Request.Builder builder) {
        builder.header("Accept", "application/json");
        if (hasText(config.getApiKey())) {
            builder.header("x-chroma-token", config.getApiKey().trim());
        }
        Request request = builder.build();
        try (Response response = HTTP_CLIENT.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new ChromaHttpException(response.code(), request);
            }
            return response.body() == null ? "" : response.body().string();
        } catch (IOException e) {
            throw new IllegalStateException("Chroma request failed: " + request.url().encodedPath(), e);
        }
    }

    static class ChromaHttpException extends RuntimeException {
        private final int statusCode;

        ChromaHttpException(int statusCode, Request request) {
            super("Chroma HTTP " + statusCode + " for " + request.method() + " " + request.url().encodedPath());
            this.statusCode = statusCode;
        }

        int getStatusCode() {
            return statusCode;
        }
    }

    private JsonNode readTree(String json) {
        try {
            return OBJECT_MAPPER.readTree(json);
        } catch (IOException e) {
            throw new RuntimeException("Failed to parse response json", e);
        }
    }

    private String toJson(Object payload) {
        try {
            return OBJECT_MAPPER.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize request json", e);
        }
    }

    private String resolveCategory(String category) {
        String name = hasText(category) ? category : config.getDefaultCategory();
        if (!hasText(name)) {
            throw new IllegalArgumentException("Chroma requires a category or a configured default_category");
        }
        return name;
    }

    private String readText(JsonNode node, String... names) {
        if (node == null) {
            return null;
        }
        for (String name : names) {
            JsonNode value = node.path(name);
            if (!value.isMissingNode() && !value.isNull() && hasText(value.asText())) {
                return value.asText();
            }
        }
        return null;
    }

    private Map<String, Object> toObjectMap(Map<String, String> source) {
        return source == null || source.isEmpty() ? null : new LinkedHashMap<>(source);
    }

    // Chroma expects one predicate per level. Preserve nested operators and their operands,
    // especially empty lists: dropping a predicate could broaden a delete.
    private Map<String, Object> filter(Map<String, Object> source) {
        if (source == null || source.isEmpty()) {
            return null;
        }
        if (source.size() == 1) {
            return source;
        }
        List<Map<String, Object>> predicates = new ArrayList<>();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            predicates.add(Collections.singletonMap(entry.getKey(), entry.getValue()));
        }
        return Collections.singletonMap("$and", predicates);
    }

    private boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}

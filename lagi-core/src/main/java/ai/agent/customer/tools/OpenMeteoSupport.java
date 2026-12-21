package ai.agent.customer.tools;

import ai.utils.ApiInvokeUtil;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;

import java.lang.reflect.Type;
import java.net.URLEncoder;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

final class OpenMeteoSupport {
    private static final Gson GSON = new Gson();
    private static final Type MAP_TYPE = new TypeToken<Map<String, Object>>() { }.getType();
    // The production Tomcat still supports legacy JVMs that cannot negotiate
    // TLS with these public, keyless data services. These endpoints expose no
    // credentials and are deliberately limited to location lookups.
    private static final String GEOCODING_URL = "http://geocoding-api.open-meteo.com/v1/search";

    private OpenMeteoSupport() {
    }

    static City locate(String place) {
        if (place == null || place.trim().isEmpty()) {
            return null;
        }
        String url = GEOCODING_URL + "?name=" + encode(place.trim())
                + "&count=1&language=zh&format=json";
        String response = ApiInvokeUtil.get(url, null, null, 15, TimeUnit.SECONDS);
        if (response == null) {
            return locateWithPhoton(place);
        }
        Map<String, Object> root = GSON.fromJson(response, MAP_TYPE);
        Object resultsValue = root == null ? null : root.get("results");
        if (!(resultsValue instanceof java.util.List) || ((java.util.List<?>) resultsValue).isEmpty()) {
            return locateWithPhoton(place);
        }
        Object first = ((java.util.List<?>) resultsValue).get(0);
        if (!(first instanceof Map)) {
            return locateWithPhoton(place);
        }
        Map<String, Object> result = (Map<String, Object>) first;
        Double latitude = number(result.get("latitude"));
        Double longitude = number(result.get("longitude"));
        if (latitude == null || longitude == null) {
            return locateWithPhoton(place);
        }
        return new City(text(result.get("name"), place), latitude, longitude);
    }

    /** Photon covers named landmarks that the city-oriented weather geocoder does not index. */
    private static City locateWithPhoton(String place) {
        String url = "http://photon.komoot.io/api/?q=" + encode(place.trim()) + "&limit=1";
        String response = ApiInvokeUtil.get(url, null,
                Collections.singletonMap("User-Agent", "Mozilla/5.0"), 15, TimeUnit.SECONDS);
        if (response == null) {
            return null;
        }
        Map<String, Object> root = GSON.fromJson(response, MAP_TYPE);
        Object featuresValue = root == null ? null : root.get("features");
        if (!(featuresValue instanceof List) || ((List<?>) featuresValue).isEmpty()) {
            return null;
        }
        Object first = ((List<?>) featuresValue).get(0);
        if (!(first instanceof Map)) {
            return null;
        }
        Map<?, ?> feature = (Map<?, ?>) first;
        Object geometryValue = feature.get("geometry");
        if (!(geometryValue instanceof Map)) {
            return null;
        }
        Object coordinatesValue = ((Map<?, ?>) geometryValue).get("coordinates");
        if (!(coordinatesValue instanceof List) || ((List<?>) coordinatesValue).size() < 2) {
            return null;
        }
        List<?> coordinates = (List<?>) coordinatesValue;
        Double longitude = number(coordinates.get(0));
        Double latitude = number(coordinates.get(1));
        if (latitude == null || longitude == null) {
            return null;
        }
        Object propertiesValue = feature.get("properties");
        String name = place;
        if (propertiesValue instanceof Map) {
            name = text(((Map<?, ?>) propertiesValue).get("name"), place);
        }
        return new City(name, latitude, longitude);
    }

    static Map<String, Object> getJson(String url) {
        String response = ApiInvokeUtil.get(url, null, null, 20, TimeUnit.SECONDS);
        if (response == null) {
            return Collections.emptyMap();
        }
        Map<String, Object> result = GSON.fromJson(response, MAP_TYPE);
        return result == null ? Collections.<String, Object>emptyMap() : result;
    }

    static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception ignored) {
            return value;
        }
    }

    static Double number(Object value) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        try {
            return value == null ? null : Double.valueOf(value.toString());
        } catch (Exception ignored) {
            return null;
        }
    }

    static String text(Object value, String fallback) {
        return value == null || value.toString().trim().isEmpty() ? fallback : value.toString();
    }

    static final class City {
        final String name;
        final double latitude;
        final double longitude;

        private City(String name, double latitude, double longitude) {
            this.name = name;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }
}

package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class MoviesApiTest {
    private static MoviesStore store;
    private static MoviesServer server;
    private static HttpClient client;
    private static String baseUrl;

    private static final String MOVIES_PATH = "/movies";
    private static final String JSON_CONTENT_TYPE = "application/json; charset=UTF-8";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(2);

    @BeforeAll
    static void beforeAll() {
        store = new MoviesStore();
        server = new MoviesServer(store, 0);
        server.start();

        baseUrl = "http://localhost:" + server.getPort();
        client = HttpClient.newHttpClient();
    }

    @BeforeEach
    void beforeEach() {
        store.clear();
    }

    @AfterAll
    static void afterAll() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    void getMovies_whenEmpty_returnsEmptyArray() throws Exception {
        HttpResponse<String> response = getMovies();
        //Тест на работу сервера
        assertJsonResponse(200, response);


        assertEmptyJsonArray(response);

    }


    @Test
    void getMovies_whenStoreHasMovie_returnsIt() throws Exception {
        Movie expected = store.add("Троя", 2004);

        HttpResponse<String> response = getMovies();

        assertEquals(200, response.statusCode());
        List<Movie> movies = new Gson().fromJson(response.body(),
                new ListOfMoviesTypeToken().getType());

        assertEquals(1, movies.size(), "Ожидается добавление одного фильма");

        Movie movie = movies.get(0);
        assertEquals(expected.getMovieId(), movie.getMovieId());
        assertEquals(expected.getTitle(), movie.getTitle());
        assertEquals(expected.getMovieYear(), movie.getMovieYear());
    }

    @Test
    void ostMovies_withValidData_addsMovie() throws Exception {

        String json = "{\"title\":\"Троя\",\"year\":2004}";

        HttpResponse<String> response = postMovie(json);

        assertJsonResponse(201, response);

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        int id = jsonObj.get("id").getAsInt();

        assertTrue(id > 0, "Сервер должен присвоить фильму id");
        assertEquals("Троя", jsonObj.get("title").getAsString());
        assertEquals(2004, jsonObj.get("year").getAsInt());

        List<Movie> listSaved = store.returnAll();
        assertEquals(1, listSaved.size(), "Фильм должен сохраняться в хранилище");
        assertEquals(id, listSaved.get(0).getMovieId());
    }

    @Test
    void postMovies_withEmptyTitle() throws Exception {

        String json = "{\"title\":\"\",\"year\":2004}";

        HttpResponse<String> response = postMovie(json);

        //тесты POST с пустым полем title
        assertEquals(422, response.statusCode(), "/POST должен вернуть статус 422");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать описание ошибки");
        assertTrue(jsonObj.has("details"), "Ответ должен содержать описание ошибки");
        assertTrue(jsonObj.getAsJsonArray("details").size() > 0,
                "В описание должна быть хотя бы одна ошибка");
        assertTrue(store.returnAll().isEmpty(), "Фильм с пустым названием не должен сохраняться");
    }

    @Test
    void postMovies_withTitleLongerThan100Characters() throws Exception {

        JsonObject jsonObj = new JsonObject();
        jsonObj.addProperty("title", "a".repeat(101));
        jsonObj.addProperty("year", 2004);

        HttpResponse<String> response = postMovie(jsonObj.toString());
        //Тест на ограничение количества символов в title
        assertEquals(422, response.statusCode(),
                "Название более 100 сомволов должно быть отклонено");

        JsonObject error = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(error.has("error"), "Ответ должен содержать описание ошибка");
        assertTrue(error.has("details"), "Ответ должен содержать описание ошибка");
        assertTrue(error.getAsJsonArray("details").size() > 0);
        assertTrue(store.returnAll().isEmpty(),
                "Фильм со слишком длинным названием не должен сохраняться");
    }

    //Тесты на проверку возраста фильмов
    @Test
    void postMovies_withYearBefore1888() throws Exception {
        assertInvalidMovieYear(1887);
    }

    @Test
    void postMovies_withYearAfterNextYear() throws Exception {
        assertInvalidMovieYear(Year.now().getValue() + 2);
    }

    @Test
        //проверка Content-Type для POST
    void postMovies_withWrongContentType() throws Exception {

        HttpResponse<String> response = postJson(
                MOVIES_PATH, "{\"title\":\"Троя\",\"year\":2004}", "text/plain");

        assertEquals(415, response.statusCode(),
                "POST с Content-Type text/plain должен вернуть 415");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать описание ошибки");
        assertTrue(store.returnAll().isEmpty(),
                "Запрос с неверным Content-Type не должен сохранять фильм");

    }

    @Test
    void postMovies_withMalformedJson() throws Exception {
        assertRejectedMovieRequest("{\"title\":", 400, 0);
    }

    @Test
    void postMovies_withEmptyBody() throws Exception {
        assertRejectedMovieRequest("", 400, 0);
    }

    @Test
    void postMovies_withNullFields() throws Exception {
        assertRejectedMovieRequest("{\"title\":null,\"year\":null}", 422, 2);
    }

    @Test
    void postMovies_withWrongTitleType() throws Exception {
        assertRejectedMovieRequest("{\"title\":123,\"year\":2004}", 422, 1);
    }

    @Test
    void getMovie_withExistingId_returnsMovie() throws Exception {

        store.add("Король лев", 1994);
        Movie expected = store.add("Троя", 2004);

        HttpResponse<String> response = getMovie(String.valueOf(expected.getMovieId()));

        //Тесты на возвращение фильма как Json обьект
        assertJsonResponse(200, response);

        var json = JsonParser.parseString(response.body());
        assertTrue(json.isJsonObject(), "Ожидается Json-обьект");

        JsonObject movie = json.getAsJsonObject();
        assertEquals(expected.getMovieId(), movie.get("id").getAsInt());
        assertEquals("Троя", movie.get("title").getAsString());
        assertEquals(2004, movie.get("year").getAsInt());
    }

    @Test
    void getMovie_withMissingId() throws Exception {

        HttpResponse<String> response = getMovie("123");
        //GET тест на запрос фильма которого нет
        assertEquals(404, response.statusCode());
        assertTrue(!response.body().isBlank(), "Ожидается Json с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать поле error");
    }

    @Test
    void getMovie_withNonNumericId() throws Exception {

        HttpResponse<String> response = getMovie("abc");
        //Тест на преобразование abc в числовой id
        assertEquals(400, response.statusCode());
        assertTrue(!response.body().isBlank(), "Ожидается Json с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать поле error");
    }

    @Test
    void deleteMovie_withExistingId() throws Exception {

        Movie movie = store.add("Троя", 2004);
        HttpResponse<String> response = deleteMovie(String.valueOf(movie.getMovieId()));
        //Тест на проверку DELETE по ID
        assertJsonResponse(204, response);
        assertEquals("", response.body(), "Ответ 204 должен быть без тела");
        assertNull(store.findById(movie.getMovieId()), "Фильм должен быть удален");
    }

    @Test
    void deleteMovie_withMissingId() throws Exception {

        HttpResponse<String> response = deleteMovie("123");

        //Попытка удаления фильма которого нет
        assertEquals(404, response.statusCode());
        assertTrue(!response.body().isBlank(), "Ожидается Json с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать error");
    }

    @Test
    void deleteMovie_withNonNumerId() throws Exception {

        HttpResponse<String> response = deleteMovie("abc");
        //Проверка на присутствие error в Json ответе
        assertEquals(400, response.statusCode());
        assertTrue(!response.body().isBlank(), "Ожидается JSON с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать поле error");
    }

    @Test
    void getMovies_withYear_returnsOnlyMatchingMovies() throws Exception {

        store.add("Троя", 2004);
        store.add("Терминал", 2004);
        store.add("Король лев", 1994);

        HttpResponse<String> response = requestMovieByYear("2004");
        //Тесты на фильтрацию по году
        assertJsonResponse(200, response);

        List<Movie> movies = new Gson().fromJson(response.body(), new ListOfMoviesTypeToken().getType());
        assertEquals(2, movies.size(), "Ожидаются 2 фильма за 2004 год");
        assertTrue(movies.stream().allMatch(movie -> movie.getMovieYear() == 2004),
                "Все фильмы должны быть за 2004 год");
    }

    @Test
    void getMovies_withYearWithoutMatches() throws Exception {
        store.add("Троя", 2004);

        HttpResponse<String> response = requestMovieByYear("1999");
        //Тест на возвращение пустого масива в случае отсутствия фильмов
        assertJsonResponse(200, response);
        assertEmptyJsonArray(response);
    }

    @Test
    void getMovies_withNonNumerYear() throws Exception {
        HttpResponse<String> response = requestMovieByYear("abc");

        //Если year не число
        assertEquals(400, response.statusCode());
        assertTrue(!response.body().isBlank(), "Ожидается JSON с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать поле error");
    }

    @Test
    void movies_withUnsupportedMethod() throws Exception {

        HttpResponse<String> response = send(
                requestTo(MOVIES_PATH).PUT(HttpRequest.BodyPublishers.noBody()).build());

        //Тест на проверку методов
        assertEquals(405, response.statusCode());
        assertEquals("GET, POST",
                response.headers().firstValue("Allow").orElse(""));
        assertTrue(!response.body().isBlank(), "Ожидается Json с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать поле error");
    }

    @Test
    void putMovieById_returns405WithAllowedMethods() throws Exception {
        Movie existing = store.add("Троя", 2004);

        HttpResponse<String> response = send(requestTo(MOVIES_PATH + "/" + existing.getMovieId())
                .PUT(HttpRequest.BodyPublishers.noBody())
                .build());

        assertJsonResponse(405, response);
        assertEquals("GET, DELETE", response.headers().firstValue("Allow").orElse(""));

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertEquals("Метод не поддерживается", jsonObj.get("error").getAsString());
        assertEquals(List.of(existing), store.returnAll(),
                "Список фильмов должен остаться прежним");
    }

    @Test
    void postMovies_withInvalidTitleAndYear_returnsBothErrors() throws Exception {
        HttpResponse<String> response = postMovie("{\"title\":\"\",\"year\":1887}");

        assertJsonResponse(422, response);

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertEquals("Ошибка валидации", jsonObj.get("error").getAsString());

        List<String> details = new ArrayList<>();
        jsonObj.getAsJsonArray("details").forEach(detail -> details.add(detail.getAsString()));

        assertEquals(2, details.size());
        assertTrue(details.stream().anyMatch(detail -> detail.contains("пустым")),
                "Ожидается ошибка о пустом названии");
        assertTrue(details.stream().anyMatch(detail -> detail.contains("1888")),
                "Ожидается ошибка о допустимом диапазоне года");
        assertTrue(store.returnAll().isEmpty());
    }

    @Test
    void postMovies_withMissingFields() throws Exception {
        HttpResponse<String> response = postMovie("{}");

        //Тест на отсутствующие поля
        assertJsonResponse(422, response);

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"));
        assertEquals(2, jsonObj.getAsJsonArray("details").size(),
                "Ожидается по одной ошибке для title и year");
        assertTrue(store.returnAll().isEmpty());
    }

    @Test
    void postMovies_withStringYear() throws Exception {
        assertInvalidYearBody("{\"title\":\"Троя\",\"year\":\"abc\"}");
    }

    @Test
    void postMovies_withFractionalYear() throws Exception {
        assertInvalidYearBody("{\"title\":\"Троя\",\"year\":2004.5}");
    }

    @Test
    void postMovies_withoutYear() throws Exception {
        assertInvalidYearBody("{\"title\":\"Троя\"}");
    }

    private void assertInvalidYearBody(String body) throws Exception {
        HttpResponse<String> response = postMovie(body);

        assertJsonResponse(422, response);

        JsonObject error = JsonParser.parseString(response.body()).getAsJsonObject();
        assertEquals("Ошибка валидации", error.get("error").getAsString());
        assertTrue(error.has("details") && error.get("details").isJsonArray(),
                "Ожидается массив details");
        assertEquals(1, error.getAsJsonArray("details").size(),
                "Ожидается одна ошибка в поле year");
        assertTrue(store.returnAll().isEmpty(),
                "Фильм с некорректным годом не должен сохраниться");
    }

    @Test
    void postMovieById_returns405WithoutCreatingMovie() throws Exception {
        Movie existing = store.add("Троя", 2004);

        HttpResponse<String> response = postJson(
                MOVIES_PATH + "/" + existing.getMovieId(),
                "{\"title\":\"Король лев\",\"year\":1994}", JSON_CONTENT_TYPE);

        assertJsonResponse(405, response);
        assertEquals("GET, DELETE", response.headers().firstValue("Allow").orElse(""));

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"));
        assertEquals(List.of(existing), store.returnAll(),
                "Список фильмов должен остаться прежним");
    }

    private void assertEmptyJsonArray(HttpResponse<String> response) {
        var json = JsonParser.parseString(response.body());

        assertTrue(json.isJsonArray(), "Ожидается Json-массив");
        assertEquals(0, json.getAsJsonArray().size(), "Массив должен быть пустым");
    }

    private void assertRejectedMovieRequest(String body, int expectedStatus,
                                            int expectedValidationErrors) throws Exception {
        List<Movie> before = store.returnAll();

        HttpResponse<String> response = postMovie(body);

        assertJsonResponse(expectedStatus, response);

        var json = JsonParser.parseString(response.body());
        assertTrue(json.isJsonObject(), "Ожидается JSON-объект ошибки");

        JsonObject jsonObj = json.getAsJsonObject();
        var message = jsonObj.get("error");
        assertTrue(message != null && message.isJsonPrimitive()
                && message.getAsJsonPrimitive().isString()
                && !message.getAsString().isBlank(), "Ожидается описание ошибки");

        if (expectedValidationErrors > 0) {
            var details = jsonObj.get("details");
            assertTrue(details != null && details.isJsonArray(),
                    "Ожидается массив details");
            assertEquals(expectedValidationErrors, details.getAsJsonArray().size());
            for (var detail : details.getAsJsonArray()) {
                assertTrue(detail.isJsonPrimitive() && detail.getAsJsonPrimitive().isString(),
                        "Каждый элемент details должен быть строкой");
            }
        }

        assertEquals(before, store.returnAll(),
                "Отклонённый запрос не должен менять хранилище");
    }

    private void assertInvalidMovieYear(int year) throws Exception {

        JsonObject jsonObj = new JsonObject();
        jsonObj.addProperty("title", "Троя");
        jsonObj.addProperty("year", year);

        HttpResponse<String> response = postMovie(jsonObj.toString());

        assertEquals(422, response.statusCode(), "Год вне диапозона " + year);

        JsonObject error = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(error.has("error"), "Ответ должен содержать описание ошибки");
        assertTrue(error.getAsJsonArray("details").size() > 0,
                "Ответ должен содержать причину ошибки");
        assertTrue(store.returnAll().isEmpty(),
                "Фильм с недоступным годом не должен сохраняться");
    }

    private HttpRequest.Builder requestTo(String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path))
                .timeout(REQUEST_TIMEOUT);
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return client.send(
                request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> getMovies() throws Exception {
        return send(requestTo(MOVIES_PATH).GET().build());
    }

    private HttpResponse<String> requestMovieByYear(String year) throws Exception {
        return send(requestTo(MOVIES_PATH + "?year=" + year).GET().build());
    }

    private HttpResponse<String> getMovie(String id) throws Exception {
        return send(requestTo(MOVIES_PATH + "/" + id).GET().build());
    }

    private HttpResponse<String> deleteMovie(String id) throws Exception {
        return send(requestTo(MOVIES_PATH + "/" + id).DELETE().build());
    }

    private HttpResponse<String> postMovie(String json) throws Exception {
        return postJson(MOVIES_PATH, json, JSON_CONTENT_TYPE);
    }

    private HttpResponse<String> postJson(String path, String json, String contentType)
            throws Exception {
        return send(requestTo(path)
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build());
    }

    private void assertJsonResponse(int status, HttpResponse<String> response) {
        assertEquals(status, response.statusCode(), response.body());
        assertEquals(JSON_CONTENT_TYPE,
                response.headers().firstValue("Content-Type").orElse(""));
    }
}
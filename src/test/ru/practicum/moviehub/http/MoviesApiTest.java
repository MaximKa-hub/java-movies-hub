package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practicum.moviehub.MovieHubApp;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Year;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class MoviesApiTest {
    private static MoviesStore store;
    private static MoviesServer server;
    private static HttpClient client;
    private static String baseUrl;

    @BeforeAll
    static void beforeAll() {
        store = new MoviesStore();
        server = new MoviesServer(store, 8080);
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
        assertEquals(200, response.statusCode(),
                "GET movies/ должен вернуть 200");

        assertEquals("application/json; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElse(""),
                "Ожидается JSON с кодировкой UTF-8");

        assertEquals("[]", response.body().trim(),
                "Должен вернуться пустой массив, при пустом массиве");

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

        String path = "{\"title\":\"Троя\",\"year\":2004}";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies"))
                .timeout(Duration.ofSeconds(2))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(path, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertEquals(201, response.statusCode(), "POST должен вернуться код 201");
        assertEquals("application/json; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElse(""));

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

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies"))
                .timeout(Duration.ofSeconds(2))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.
                ofString(StandardCharsets.UTF_8));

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

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies"))
                .timeout(Duration.ofSeconds(2))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(jsonObj.toString()
                        , StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.
                ofString(StandardCharsets.UTF_8));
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

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies"))
                .timeout(Duration.ofSeconds(2))
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("{\"title\":\"Троя\",\"year\":2004}",
                        StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertEquals(415, response.statusCode(),
                "POST с Content-Type text/plain должен вернуть 415");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать описание ошибки");
        assertTrue(store.returnAll().isEmpty(),
                "Запрос с неверным Content-Type не должен сохранять фильм");

    }

    @Test
    void postMovies_withMalformedJson() throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies"))
                .timeout(Duration.ofSeconds(2))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString("{\"title\":", StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        //некоректные JSON в POST
        assertEquals(400, response.statusCode(), "Некоректные JSON должен приводить к ответу 400");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать описание ошибки");
        assertTrue(store.returnAll().isEmpty(), "Запрос с некоректным Json не должен сохранять фильм");
    }

    @Test
    void getMovie_withExistingId_returnsMovie() throws Exception {

        store.add("Король лев", 1994);
        Movie expected = store.add("Троя", 2004);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies/" + expected.getMovieId()))
                .timeout(Duration.ofSeconds(2))
                .header("Content-Type", "application/json; charset=UTF-8")
                .GET()
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        //Тесты на возвращение фильма как Json обьект
        assertEquals(200, response.statusCode());
        assertEquals("application/json; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElse(""));

        var json = JsonParser.parseString(response.body());
        assertTrue(json.isJsonObject(), "Ожидается Json-обьект");

        JsonObject movie = json.getAsJsonObject();
        assertEquals(expected.getMovieId(), movie.get("id").getAsInt());
        assertEquals("Троя", movie.get("title").getAsString());
        assertEquals(2004, movie.get("year").getAsInt());
    }

    @Test
    void getMovie_withMissingId() throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies/123"))
                .timeout(Duration.ofSeconds(2))
                .header("Content-Type", "application/json; charset=UTF-8")
                .GET()
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        //GET тест на запрос фильма которого нет
        assertEquals(404, response.statusCode());
        assertTrue(!response.body().isBlank(), "Ожидается Json с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать поле error");
    }

    @Test
    void getMovie_withNonNumericId() throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies/abc"))
                .timeout(Duration.ofSeconds(2))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        //Тест на преобразование abc в числовой id
        assertEquals(400, response.statusCode());
        assertTrue(!response.body().isBlank(), "Ожидается Json с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать поле error");
    }

    @Test
    void deleteMovie_withExistingId() throws Exception {

        Movie movie = store.add("Троя", 2004);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies/" + movie.getMovieId()))
                .timeout(Duration.ofSeconds(2))
                .DELETE()
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        //Тест на проверку DELETE по ID
        assertEquals(204, response.statusCode());
        assertEquals("application/json; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElse(""));
        assertEquals("", response.body(), "Ответ 204 должен быть без тела");
        assertNull(store.findById(movie.getMovieId()), "Фильм должен быть удален");
    }

    @Test
    void deleteMovie_withMissingId() throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies/123"))
                .timeout(Duration.ofSeconds(2))
                .DELETE()
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        //Попытка удаления фильма которого нет
        assertEquals(404, response.statusCode());
        assertTrue(!response.body().isBlank(), "Ожидается Json с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать error");
    }

    @Test
    void deleteMovie_withNonNumerId() throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies/abc"))
                .timeout(Duration.ofSeconds(2))
                .DELETE()
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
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

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies?year=2004"))
                .timeout(Duration.ofSeconds(2))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        //Тесты на фильтрацию по году
        assertEquals(200, response.statusCode());
        assertEquals("application/json; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElse(""));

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
        assertEquals(200, response.statusCode());
        assertEquals("application/json; charset=UTF-8",
                response.headers().firstValue("Content-Type").orElse(""));
        assertEquals("[]", response.body().trim());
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

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies"))
                .timeout(Duration.ofSeconds(2))
                .PUT(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        //Тест на проверку PUT
        assertEquals(405, response.statusCode());
        assertTrue(!response.body().isBlank(), "Ожидается Json с описанием ошибки");

        JsonObject jsonObj = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(jsonObj.has("error"), "Ответ должен содержать поле error");
    }

    private HttpResponse<String> requestMovieByYear(String year) throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies?year=" + year))
                .timeout(Duration.ofSeconds(2))
                .GET()
                .build();

        return client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private void assertInvalidMovieYear(int year) throws Exception {

        JsonObject jsonObj = new JsonObject();
        jsonObj.addProperty("title", "Троя");
        jsonObj.addProperty("year", year);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies"))
                .timeout(Duration.ofSeconds(2))
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(jsonObj.toString(),
                        StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertEquals(422, response.statusCode(), "Год вне диапозона " + year);

        JsonObject error = JsonParser.parseString(response.body()).getAsJsonObject();
        assertTrue(error.has("error"), "Ответ должен содержать описание ошибки");
        assertTrue(error.getAsJsonArray("details").size() > 0,
                "Ответ должен содержать причину ошибки");
        assertTrue(store.returnAll().isEmpty(),
                "Фильм с недоступным годом не должен сохраняться");
    }

    private HttpResponse<String> getMovies() throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/movies"))
                .timeout(Duration.ofSeconds(2))
                .GET()
                .build();

        return client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

    }
}
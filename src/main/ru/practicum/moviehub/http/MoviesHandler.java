package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.sun.net.httpserver.HttpExchange;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.List;

public class MoviesHandler extends BaseHttpHandler {
    private final MoviesStore store;
    private final Gson gson = new Gson();

    public MoviesHandler(MoviesStore store) {
        this.store = store;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {

        try {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();

            if ("GET".equals(method)) {

                if ("/movies".equals(path)) {
                    getMovies(ex);

                } else if (path.startsWith("/movies/")) {
                    String idText = path.substring("/movies/".length());
                    getMovieById(ex, idText);

                } else {
                    ex.sendResponseHeaders(404, -1);
                }

            } else if ("POST".equals(method)) {
                createMovie(ex);

            } else if ("DELETE".equals(method) && path.startsWith("/movies/")) {
                String idText = path.substring("/movies/".length());
                deleteMovieById(ex, idText);

            } else {
                ex.getResponseHeaders().set("Allow", "GET, POST");
                sendError(ex, 405, "Метод не поддерживается");
            }
        } finally {
            ex.close();
        }
    }

    public void createMovie(HttpExchange ex) throws IOException {
        int maxYear = Year.now().getValue();
        String contentType = ex.getRequestHeaders().getFirst("Content-Type");

        if (contentType == null
                || !"application/json".equalsIgnoreCase(contentType.split(";", 2)[0].trim())) {
            sendError(ex, 415, "Ошибка валидации",
                    List.of("Неверно указан Content-Type, ожидается application/json"));
            return;
        }

        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        JsonObject jsonObj;

        try {
            jsonObj = gson.fromJson(body, JsonObject.class);
        } catch (JsonSyntaxException e) {
            sendError(ex, 400, "Некоректный Json", List.of("Не удалось разобрать запрос"));
            return;
        }

        String title = jsonObj.get("title").getAsString();

        if (title.isBlank()) {
            sendError(ex, 422, "Ошибка валидации", List.of("Название не должно быть пустым!"));
            return;
        }

        if (title.codePointCount(0, title.length()) > 100) {
            sendError(ex, 422, "Ошибка валидации",
                    List.of("Название должно содержать не более 100 символов"));
            return;
        }

        int year = jsonObj.get("year").getAsInt();
        if (year < 1888 || year > maxYear) {
            sendError(ex, 422, "Ошибка валидации",
                    List.of("Год должен быть от 1888 до " + maxYear + " включительно"));
            return;
        }

        Movie created = store.add(title, year);
        baseHandle(ex, 201, gson.toJson(created));
    }

    private void getMovieById(HttpExchange ex, String idText) throws IOException {
        int id;
        try {
            id = Integer.parseInt(idText);
        } catch (NumberFormatException e) {
            sendError(ex, 400, "Некорректный ID");
            return;
        }

        Movie movie = store.findById(id);
        if (movie == null) {
            sendError(ex, 404, "Фильм не найден");
            return;
        }
        baseHandle(ex, 200, gson.toJson(movie));
    }

    private void deleteMovieById(HttpExchange ex, String idText) throws IOException {
        int id;

        try {
            id = Integer.parseInt(idText);
        } catch (NumberFormatException e) {
            sendError(ex, 400, "Некорректный ID");
            return;
        }

        if (!store.deleteById(id)) {
            sendError(ex, 404, "Фильм не найден");
            return;
        }
        sendNoContent(ex);
    }

    private void getMovies(HttpExchange ex) throws IOException {
        String query = ex.getRequestURI().getQuery();

        if (query == null) {
            baseHandle(ex, 200, gson.toJson(store.returnAll()));
            return;
        }

        if (!query.matches("year=[0-9]{4}")) {
            sendError(ex, 400, "Некоректный параметр запроса: year");
        }

        int year = Integer.parseInt(query.substring("year=".length()));
        baseHandle(ex, 200, gson.toJson(store.findByYear(year)));
    }

    private void sendError(HttpExchange ex, int status, String message) throws IOException {
        sendError(ex, status, message, List.of());
    }

    private void sendError(HttpExchange ex, int status, String message, List<String> details) throws IOException {
        ErrorResponse error = new ErrorResponse(message, details);
        baseHandle(ex, status, gson.toJson(error));
    }
}

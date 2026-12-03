package ru.practicum.moviehub.http;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.sun.net.httpserver.HttpExchange;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.ArrayList;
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

            if ("/movies".equals(path)) {
                if ("GET".equals(method)) {
                    getMovies(ex);
                } else if ("POST".equals(method)) {
                    createMovie(ex);
                } else {
                    sendMethodNotAllowed(ex, "GET, POST");
                }
                return;
            }

            String itemPrefix = "/movies/";
            if (path.startsWith(itemPrefix)) {
                String idText = path.substring(itemPrefix.length());

                if (!idText.isEmpty() && !idText.contains("/")) {
                    if ("GET".equals(method)) {
                        getMovieById(ex, idText);
                    } else if ("DELETE".equals(method)) {
                        deleteMovieById(ex, idText);
                    } else {
                        sendMethodNotAllowed(ex, "GET, DELETE");
                    }
                    return;
                }
            }
            sendError(ex, 404, "Метод не найден");
        } finally {
            ex.close();
        }
    }

    private void sendMethodNotAllowed(HttpExchange ex, String allowedMethods) throws IOException {
        ex.getResponseHeaders().set("Allow", allowedMethods);
        sendError(ex, 405, "Метод не поддерживается");
    }

    public void createMovie(HttpExchange ex) throws IOException {
        String contentType = ex.getRequestHeaders().getFirst("Content-Type");

        if (contentType == null
                || !"application/json".equalsIgnoreCase(contentType.split(";", 2)[0].trim())) {
            sendError(ex, 415, "Ошибка валидации",
                    List.of("Неверно указан Content-Type, ожидается application/json"));
            return;
        }

        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        JsonElement element;
        try (JsonReader reader = new JsonReader(new StringReader(body))) {
            element = gson.getAdapter(JsonElement.class).read(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                sendError(ex, 400, "Некорректный JSON");
                return;
            }
        } catch (IOException | IllegalStateException e) {
            sendError(ex, 400, "Некорректный JSON");
            return;
        }

        if (element == null || !element.isJsonObject()) {
            sendError(ex, 422, "Ошибка валидации",
                    List.of("Ожидается JSON-объект с полями title и year"));
            return;
        }

        JsonObject jsonObj = element.getAsJsonObject();
        List<String> details = new ArrayList<>();

        JsonElement titleField = jsonObj.get("title");
        String title = null;

        if (titleField == null || !titleField.isJsonPrimitive()
                || !titleField.getAsJsonPrimitive().isString()) {
            details.add("Поле title обязательно и должно быть строкой");
        } else {
            title = titleField.getAsString();
            if (title.isBlank()) {
                details.add("Название не должно быть пустым");
            } else if (title.codePointCount(0, title.length()) > 100) {
                details.add("Название должно содержать не более 100 символов");
            }
        }

        JsonElement yearField = jsonObj.get("year");
        int maxYear = Year.now().getValue() + 1;
        int year = 0;

        if (yearField == null || !yearField.isJsonPrimitive() || !yearField.getAsJsonPrimitive().isNumber()) {
            details.add("Поле year необходимо и обязательно должно быть числом");
        } else {
            try {
                year = Integer.parseInt(yearField.getAsString());

                if (year < 1888 || year > maxYear) {
                    details.add("Год должен быть от 1888 до " + maxYear + " включительно");
                }
            } catch (NumberFormatException e) {
                details.add("Поле year должно быть целым числом в допустимом диапазоне");
            }
        }

        if (!details.isEmpty()) {
            sendError(ex, 422, "Ошибка валидации", details);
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
            return;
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

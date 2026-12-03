package ru.practicum.moviehub.model;

import com.google.gson.annotations.SerializedName;

public class Movie {
    private final String title;
    @SerializedName("year")
    private final int movieYear;
    @SerializedName("id")
    private final int movieId;

    public Movie(String title, int movieYear, int movieId) {
        this.title = title;
        this.movieYear = movieYear;
        this.movieId = movieId;
    }

    public String getTitle() {
        return title;
    }

    public int getMovieYear() {
        return movieYear;
    }

    public int getMovieId() {
        return movieId;
    }
}
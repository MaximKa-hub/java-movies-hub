package ru.practicum.moviehub.store;

import ru.practicum.moviehub.model.Movie;

import java.util.ArrayList;
import java.util.List;

public class MoviesStore {
    private final List<Movie> moviesList = new ArrayList<>();
    private int nextId = 1;

    public Movie add(String title, int year) {
        Movie movie = new Movie(title, year, nextId++);
        moviesList.add(movie);
        return movie;
    }

    public List<Movie> returnAll() {
        return new ArrayList<>(moviesList);
    }

    public Movie findById(int id) {
        for (Movie movie : moviesList) {
            if (movie.getMovieId() == id) {
                return movie;
            }
        }
        return null;
    }

    public List<Movie> findByYear(int year) {
        List<Movie> resultSort = new ArrayList<>();

        for (Movie movie : moviesList) {
            if (movie.getMovieYear() == year) {
                resultSort.add(movie);
            }
        }
        return resultSort;
    }

    public boolean deleteById(int id) {
        return moviesList.removeIf(movie -> movie.getMovieId() == id);
    }

    public void clear() {
        moviesList.clear();
        nextId = 1;
    }
}
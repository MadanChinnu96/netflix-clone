package com.madan.netflixclone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.annotation.PostConstruct;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * Minimal, single-file Spring Boot "Netflix clone" sample.
 * - In-memory storage (no DB)
 * - Movies listing, details, search
 * - Simple user signup/login (no password encryption — for demo only)
 * - Watchlist add/remove/list
 *
 * To run:
 * 1) Put this file under src/main/java/com/madan/netflixclone/NetflixCloneApplication.java in a Spring Boot project
 * 2) Add spring-boot-starter-web dependency
 * 3) Run the application (IDE Run or `mvn spring-boot:run`)
 *
 * Endpoints:
 * GET  /api/movies
 * GET  /api/movies/{id}
 * GET  /api/movies/search?q=...
 * POST /api/users/signup  {"name":"...","email":"...","password":"..."}
 * POST /api/users/login   {"email":"...","password":"..."}
 * POST /api/users/{userId}/watchlist/{movieId}
 * DELETE /api/users/{userId}/watchlist/{movieId}
 * GET  /api/users/{userId}/watchlist
 */
@SpringBootApplication
public class NetflixCloneApplication {

    public static void main(String[] args) {
        SpringApplication.run(NetflixCloneApplication.class, args);
    }

    // --- Simple in-memory repositories ---
    static class InMemoryDatabase {
        final Map<Long, Movie> movies = new ConcurrentHashMap<>();
        final Map<Long, User> users = new ConcurrentHashMap<>();
        final AtomicLong movieIdSeq = new AtomicLong(0);
        final AtomicLong userIdSeq = new AtomicLong(0);
    }

    // --- Domain models ---
    static class Movie {
        private Long id;
        private String title;
        private String description;
        private String genre;
        private int year;
        private double rating; // 0-10

        public Movie() {}

        public Movie(Long id, String title, String description, String genre, int year, double rating) {
            this.id = id;
            this.title = title;
            this.description = description;
            this.genre = genre;
            this.year = year;
            this.rating = rating;
        }

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getGenre() { return genre; }
        public void setGenre(String genre) { this.genre = genre; }
        public int getYear() { return year; }
        public void setYear(int year) { this.year = year; }
        public double getRating() { return rating; }
        public void setRating(double rating) { this.rating = rating; }
    }

    static class User {
        private Long id;
        private String name;
        private String email;
        private String password; // plain text for demo ONLY
        private Set<Long> watchlist = new HashSet<>();

        public User() {}

        public User(Long id, String name, String email, String password) {
            this.id = id;
            this.name = name;
            this.email = email;
            this.password = password;
        }

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public Set<Long> getWatchlist() { return watchlist; }
        public void setWatchlist(Set<Long> watchlist) { this.watchlist = watchlist; }
    }

    // --- Controllers and services ---
    @RestController
    @RequestMapping("/api/movies")
    static class MovieController {
        private final InMemoryDatabase db;

        public MovieController() {
            this.db = AppConfig.DB;
        }

        @GetMapping
        public List<Movie> listMovies(@RequestParam(value = "genre", required = false) String genre) {
            return db.movies.values().stream()
                    .filter(m -> genre == null || m.getGenre().equalsIgnoreCase(genre))
                    .sorted(Comparator.comparing(Movie::getTitle))
                    .collect(Collectors.toList());
        }

        @GetMapping("/{id}")
        public ResponseEntity<Movie> getMovie(@PathVariable Long id) {
            Movie m = db.movies.get(id);
            if (m == null) return ResponseEntity.notFound().build();
            return ResponseEntity.ok(m);
        }

        @GetMapping("/search")
        public List<Movie> search(@RequestParam("q") String query) {
            String q = query.toLowerCase();
            return db.movies.values().stream()
                    .filter(m -> m.getTitle().toLowerCase().contains(q) || m.getDescription().toLowerCase().contains(q))
                    .collect(Collectors.toList());
        }
    }

    @RestController
    @RequestMapping("/api/users")
    static class UserController {
        private final InMemoryDatabase db;

        public UserController() {
            this.db = AppConfig.DB;
        }

        static class SignupRequest { public String name; public String email; public String password; }
        static class LoginRequest { public String email; public String password; }

        @PostMapping("/signup")
        public ResponseEntity<User> signup(@RequestBody SignupRequest req) {
            // naive email uniqueness check
            boolean exists = db.users.values().stream().anyMatch(u -> u.getEmail().equalsIgnoreCase(req.email));
            if (exists) return ResponseEntity.status(HttpStatus.CONFLICT).build();

            Long id = db.userIdSeq.incrementAndGet();
            User u = new User(id, req.name, req.email, req.password);
            db.users.put(id, u);
            return ResponseEntity.status(HttpStatus.CREATED).body(withoutPassword(u));
        }

        @PostMapping("/login")
        public ResponseEntity<User> login(@RequestBody LoginRequest req) {
            Optional<User> found = db.users.values().stream()
                    .filter(u -> u.getEmail().equalsIgnoreCase(req.email) && u.getPassword().equals(req.password))
                    .findFirst();
            if (found.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            return ResponseEntity.ok(withoutPassword(found.get()));
        }

        @PostMapping("/{userId}/watchlist/{movieId}")
        public ResponseEntity<?> addToWatchlist(@PathVariable Long userId, @PathVariable Long movieId) {
            User u = db.users.get(userId);
            Movie m = db.movies.get(movieId);
            if (u == null || m == null) return ResponseEntity.notFound().build();
            u.getWatchlist().add(movieId);
            return ResponseEntity.ok().build();
        }

        @DeleteMapping("/{userId}/watchlist/{movieId}")
        public ResponseEntity<?> removeFromWatchlist(@PathVariable Long userId, @PathVariable Long movieId) {
            User u = db.users.get(userId);
            if (u == null) return ResponseEntity.notFound().build();
            u.getWatchlist().remove(movieId);
            return ResponseEntity.noContent().build();
        }

        @GetMapping("/{userId}/watchlist")
        public ResponseEntity<List<Movie>> getWatchlist(@PathVariable Long userId) {
            User u = db.users.get(userId);
            if (u == null) return ResponseEntity.notFound().build();
            List<Movie> movies = u.getWatchlist().stream()
                    .map(db.movies::get)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            return ResponseEntity.ok(movies);
        }

        private User withoutPassword(User u) {
            User copy = new User(u.getId(), u.getName(), u.getEmail(), null);
            copy.setWatchlist(new HashSet<>(u.getWatchlist()));
            return copy;
        }
    }

    // --- Simple application configuration and initial data ---
    static class AppConfig {
        static final InMemoryDatabase DB = new InMemoryDatabase();

        @PostConstruct
        public void init() {
            // not used; controllers will refer to DB directly
        }

        static void seedSampleData() {
            // Add some sample movies
            addMovie("The Silent Sea", "A tense sci-fi survival series on a lunar mission.", "Sci-Fi", 2021, 7.2);
            addMovie("Hidden Truths", "A gripping thriller that explores conspiracies.", "Thriller", 2019, 8.0);
            addMovie("Spacebound", "An odyssey across the stars with a broken crew.", "Sci-Fi", 2023, 7.8);
            addMovie("Comedy Nights", "A light-hearted comedy to lift your mood.", "Comedy", 2020, 6.9);
        }

        static Movie addMovie(String title, String desc, String genre, int year, double rating) {
            Long id = DB.movieIdSeq.incrementAndGet();
            Movie m = new Movie(id, title, desc, genre, year, rating);
            DB.movies.put(id, m);
            return m;
        }
    }

    // Seed initial data when the app starts
    @org.springframework.stereotype.Component
    static class DataSeeder {
        @PostConstruct
        public void seed() {
            AppConfig.seedSampleData();
        }
    }
}

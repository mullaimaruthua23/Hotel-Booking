package com.hotel;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import java.net.URI;
import java.net.http.*;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BookingApiTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final LocalDate start = LocalDate.now().plusDays(5);
    private ServletWebServerApplicationContext app;
    private String url, guest, other, admin;

    @BeforeAll
    void startServer() throws Exception {
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        String password = UUID.randomUUID().toString();
        app = (ServletWebServerApplicationContext) new SpringApplicationBuilder(HotelApplication.class)
                .run("--spring.profiles.active=demo", "--server.port=0",
                        "--spring.datasource.url=jdbc:h2:mem:test;MODE=MySQL",
                        "--spring.jpa.hibernate.ddl-auto=create-drop", "--app.mail.enabled=false",
                        "--jwt.secret=" + Base64.getEncoder().encodeToString(secret),
                        "--DEMO_ADMIN_PASSWORD=" + password);
        url = "http://127.0.0.1:" + app.getWebServer().getPort() + "/api";
        guest = register("one@example.test", password);
        other = register("two@example.test", password);
        admin = call("POST", "/auth/login", null, Map.of("email", "admin@example.test",
                "password", password), 200).get("token").asText();
    }

    @AfterAll
    void stopServer() {
        if (app != null) app.close();
    }

    private String register(String email, String password) throws Exception {
        return call("POST", "/auth/register", null, Map.of("email", email, "name", "Guest",
                "password", password), 200).get("token").asText();
    }

    private HttpRequest request(String method, String path, String token, Object data) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(url + path)).header("Content-Type", "application/json");
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return builder.method(method, data == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data))).build();
    }

    private JsonNode call(String method, String path, String token, Object data, int status) throws Exception {
        var response = client.send(request(method, path, token, data), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), method + " " + path);
        return json.readTree(response.body());
    }

    private Map<String, Object> stay(int room, int from, int to) {
        return new HashMap<>(Map.of("roomId", room, "hotelId", 1, "guests", 2,
                "checkInDate", start.plusDays(from).toString(), "checkOutDate", start.plusDays(to).toString()));
    }

    @Test
    void permissions() throws Exception {
        call("GET", "/hotels", null, null, 200);
        call("GET", "/bookings/my", null, null, 401);
        call("GET", "/admin/dashboard", guest, null, 403);
        call("GET", "/admin/dashboard", admin, null, 200);
    }

    @Test
    void rejectInvalidRequests() throws Exception {
        call("POST", "/bookings", guest, stay(1, 2, 2), 400);
        call("POST", "/bookings", guest, stay(1, -8, -7), 400);
        var wrongHotel = stay(1, 3, 5);
        wrongHotel.put("hotelId", 2);
        call("POST", "/bookings", guest, wrongHotel, 400);
        var crowded = stay(1, 3, 5);
        crowded.put("guests", 3);
        call("POST", "/bookings", guest, crowded, 400);
    }

    @Test
    void ownershipCancellationAndPrice() throws Exception {
        var booking = call("POST", "/bookings", guest, stay(2, 0, 2), 200);
        assertEquals(4000.0, booking.get("totalPrice").asDouble());
        String path = "/bookings/" + booking.get("id").asLong();
        call("GET", path, guest, null, 200);
        call("GET", path, other, null, 403);
        call("PUT", path + "/cancel", other, null, 403);
        call("PUT", path + "/cancel", guest, null, 200);
        call("PUT", "/admin" + path + "/status?status=CONFIRMED", admin, null, 400);
        call("POST", "/bookings", other, stay(2, 0, 2), 200);
    }

    @Test
    void overlapAndAdjacentDates() throws Exception {
        call("POST", "/bookings", guest, stay(3, 0, 2), 200);
        call("POST", "/bookings", other, stay(3, 1, 3), 400);
        call("POST", "/bookings", other, stay(3, 2, 4), 200);
        var rooms = call("GET", "/hotels/1/rooms/available?checkIn=" + start +
                "&checkOut=" + start.plusDays(1), null, null, 200);
        for (var room : rooms) assertNotEquals(3, room.get("id").asInt());
    }

    @Test
    void simultaneousBookingsOnlyConfirmOnce() throws Exception {
        var a = client.sendAsync(request("POST", "/bookings", guest, stay(4, 1, 4)),
                HttpResponse.BodyHandlers.discarding());
        var b = client.sendAsync(request("POST", "/bookings", other, stay(4, 1, 4)),
                HttpResponse.BodyHandlers.discarding());
        int[] codes = {a.get(15, TimeUnit.SECONDS).statusCode(), b.get(15, TimeUnit.SECONDS).statusCode()};
        Arrays.sort(codes);
        assertArrayEquals(new int[]{200, 400}, codes);
    }
}

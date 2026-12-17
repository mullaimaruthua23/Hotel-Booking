# HotelBook · Room reservations

A full-stack team project built with **Java 17, Spring Boot, React and MySQL**. Guests browse hotels, check dates and manage reservations. Administrators manage inventory and track booking status.

[Booking rules](backend/src/main/java/com/hotel/service/BookingService.java) · [API tests](backend/src/test/java/com/hotel/BookingApiTest.java) · [React client](frontend/src) · [Build checks](.github/workflows/ci.yml)

## Try it locally

Use a JDK 17, Maven 3.9+, Node.js 22 and npm. The demo starts four hotels and sixteen rooms in a temporary H2 database. It binds the API to your local machine, disables email and resets data on shutdown.

Clone the repository and open two terminals in its root.

```bash
git clone https://github.com/mullaimaruthua23/Hotel-Booking.git
cd Hotel-Booking
```

**Terminal 1 — API** (Bash with OpenSSL)

```bash
export JWT_SECRET="$(openssl rand -base64 32)"
read -rsp "Choose a local demo admin password: " DEMO_ADMIN_PASSWORD
export DEMO_ADMIN_PASSWORD
mvn -f backend/pom.xml spring-boot:run -Dspring-boot.run.profiles=demo
```

For Windows PowerShell, use these commands instead.

```powershell
$key = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($key)
$rng.Dispose()
$env:JWT_SECRET = [Convert]::ToBase64String($key)
$env:DEMO_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Choose a local demo admin password' -AsSecureString)).Password
mvn -f backend/pom.xml spring-boot:run "-Dspring-boot.run.profiles=demo"
```

**Terminal 2 — React client**

```bash
cd frontend
npm ci
npm run dev
```

Open [localhost:5173](http://localhost:5173). The development server proxies `/api` to port 8080.

1. Choose **Create account** and register as a guest.
2. Open **Browse Hotels**, select a hotel, choose dates and check room availability.
3. Reserve a room. In **My Bookings**, review the total or cancel the reservation.
4. Sign out and log in as `admin@example.test` with the password you chose. Check the dashboard, edit a hotel or add a room.

## How booking works

| Rule | Implementation |
| --- | --- |
| Price | Number of nights × nightly rate in INR. A two-night stay at ₹2,000 costs ₹4,000. |
| Availability | Check-in is inclusive and check-out is exclusive. A guest can arrive on another guest's departure date. |
| Concurrent requests | The API locks the room row inside a transaction, checks for overlapping confirmed stays, then saves the booking. |
| Validation | The server checks dates, room capacity, hotel membership and availability even if the browser has stale results. |
| Access | Registration creates a guest. Spring Security authenticates bearer tokens. Guests can read and cancel their own reservations. Admin routes require the admin role. |
| Status | A confirmed booking can be cancelled or marked completed at or after check-out. Closed bookings cannot be reopened. |

## API overview

| Method | Path | Access |
| --- | --- | --- |
| POST | `/api/auth/register`, `/api/auth/login` | Public |
| GET | `/api/hotels`, `/api/hotels/search?location=Goa` | Public |
| GET | `/api/hotels/{id}/rooms/available?checkIn=YYYY-MM-DD&checkOut=YYYY-MM-DD` | Public |
| POST | `/api/bookings` | Signed in |
| GET | `/api/bookings/my`, `/api/bookings/{id}` | Owner |
| PUT | `/api/bookings/{id}/cancel` | Owner |
| GET | `/api/admin/dashboard`, `/api/admin/bookings` | Admin |
| POST | `/api/admin/hotels`, `/api/admin/rooms` | Admin |
| PUT | `/api/admin/hotels/{id}`, `/api/admin/bookings/{id}/status?status=CANCELLED` | Admin |

## Persistent development database

Start MySQL 8 with a dedicated `hotel_book` schema. Set `DB_USER`, `DB_PASSWORD` and a stable random Base64 `JWT_SECRET` of at least 32 decoded bytes in the server environment. Optionally set `DB_URL` to override `jdbc:mysql://localhost:3306/hotel_book`. Run `mvn -f backend/pom.xml spring-boot:run` without the demo profile.

MySQL mode starts without seeded accounts. Register your account, then have the database owner assign it the ADMIN role in the users table and sign in again. Hibernate updates the development schema on startup. Back up existing data before schema changes. Replace any credentials or seeded passwords previously shared in source control.

SMTP is optional. Set `MAIL_ENABLED=true`, `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME` and `MAIL_PASSWORD` to enable notifications. Keep secrets out of Git and the browser bundle.

## Run the checks

```bash
mvn -B -f backend/pom.xml verify
cd frontend
npm ci
npm run build
```

The JUnit suite starts a local HTTP server with H2 and exercises role checks, guest ownership, cancellation, pricing, invalid input, overlapping dates, adjacent stays and concurrent booking attempts. The GitHub Actions workflow runs the Maven and frontend builds on pushes and pull requests.

**Scope** — This is a portfolio demo. The dashboard sums confirmed and completed booking values. No payment or refund is processed. H2 tests do not establish MySQL concurrency behavior. Production deployment would also need versioned database migrations, hardened session storage and operational monitoring.

## Team contributions

| Contributor | Original responsibilities |
| --- | --- |
| Mullai | Authentication, authorization, Spring Security, validation and backend improvements |
| Mohan | Data model, repositories, REST controllers, MySQL integration and version control |
| Bala and Naveen | Hotel search, booking forms, responsive interface and API integration |

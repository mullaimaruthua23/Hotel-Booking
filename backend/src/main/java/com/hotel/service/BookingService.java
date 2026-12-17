package com.hotel.service;

import com.hotel.dto.*;
import com.hotel.entity.*;
import com.hotel.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BookingService {

    private final BookingRepository bookingRepo;
    private final RoomRepository roomRepo;
    private final HotelRepository hotelRepo;
    private final UserRepository userRepo;
    private final EmailService emailService;

    // A waiting transaction must see the previous reservation after acquiring the room lock.
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public BookingDto createBooking(Long userId, CreateBookingRequest req) {
        User user   = userRepo.findById(userId).orElseThrow(() -> new IllegalArgumentException("User not found"));
        Room room   = roomRepo.lockById(req.getRoomId()).orElseThrow(() -> new IllegalArgumentException("Room not found"));
        Hotel hotel = hotelRepo.findById(req.getHotelId()).orElseThrow(() -> new IllegalArgumentException("Hotel not found"));

        if (!room.getHotel().getId().equals(hotel.getId()) || !hotel.getIsActive())
            throw new IllegalArgumentException("Room does not belong to an active hotel");
        validateDates(req.getCheckInDate(), req.getCheckOutDate());
        if (bookingRepo.existsByRoomIdAndStatusAndCheckInDateLessThanAndCheckOutDateGreaterThan(
                room.getId(), Booking.BookingStatus.CONFIRMED, req.getCheckOutDate(), req.getCheckInDate()))
            throw new IllegalArgumentException("Room already booked for these dates");
        if (!room.getIsAvailable()) throw new IllegalArgumentException("Room is not available");
        if (req.getGuests() < 1 || req.getGuests() > room.getCapacity()) throw new IllegalArgumentException("Guests exceed room capacity of " + room.getCapacity());

        long nights = ChronoUnit.DAYS.between(req.getCheckInDate(), req.getCheckOutDate());
        Booking booking = bookingRepo.save(Booking.builder()
                .user(user).room(room).hotel(hotel)
                .checkInDate(req.getCheckInDate()).checkOutDate(req.getCheckOutDate())
                .guests(req.getGuests()).totalPrice(nights * room.getPricePerNight())
                .status(Booking.BookingStatus.CONFIRMED).build());
        emailService.sendBookingConfirmation(booking);
        return BookingDto.from(booking);
    }

    @Transactional
    public BookingDto cancelBooking(Long bookingId, Long userId) {
        Booking booking = bookingRepo.findById(bookingId).orElseThrow(() -> new IllegalArgumentException("Booking not found"));
        if (!booking.getUser().getId().equals(userId)) throw new AccessDeniedException("Not authorized");
        if (booking.getStatus() != Booking.BookingStatus.CONFIRMED) throw new IllegalArgumentException("Only confirmed bookings can be cancelled");
        booking.setStatus(Booking.BookingStatus.CANCELLED);
        bookingRepo.save(booking);
        emailService.sendCancellationEmail(booking);
        return BookingDto.from(booking);
    }

    public List<BookingDto> getMyBookings(Long userId) {
        return bookingRepo.findByUserIdOrderByBookedAtDesc(userId).stream().map(BookingDto::from).collect(Collectors.toList());
    }

    static void validateDates(LocalDate start, LocalDate end) {
        if (start.isBefore(LocalDate.now()) || !start.isBefore(end))
            throw new IllegalArgumentException("Choose a check-in today or later and a later check-out");
    }

    public BookingDto getBookingById(Long id, Long userId) {
        Booking booking = bookingRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("Booking not found"));
        if (!booking.getUser().getId().equals(userId)) throw new AccessDeniedException("Not authorized");
        return BookingDto.from(booking);
    }

    public List<BookingDto> getAllBookings() {
        return bookingRepo.findAllByOrderByBookedAtDesc().stream().map(BookingDto::from).collect(Collectors.toList());
    }

    @Transactional
    public BookingDto updateStatus(Long bookingId, String status) {
        Booking booking = bookingRepo.findById(bookingId).orElseThrow(() -> new IllegalArgumentException("Booking not found"));
        if (booking.getStatus() != Booking.BookingStatus.CONFIRMED)
            throw new IllegalArgumentException("Closed bookings cannot be reopened");
        Booking.BookingStatus next = Booking.BookingStatus.valueOf(status);
        if (next == Booking.BookingStatus.COMPLETED && booking.getCheckOutDate().isAfter(LocalDate.now()))
            throw new IllegalArgumentException("Cannot complete a stay before check-out");
        booking.setStatus(next);
        return BookingDto.from(bookingRepo.save(booking));
    }

    public DashboardDto getDashboard() {
        return DashboardDto.builder()
                .totalBookings(bookingRepo.count())
                .confirmedBookings(bookingRepo.countByStatus(Booking.BookingStatus.CONFIRMED))
                .cancelledBookings(bookingRepo.countByStatus(Booking.BookingStatus.CANCELLED))
                .completedBookings(bookingRepo.countByStatus(Booking.BookingStatus.COMPLETED))
                .totalHotels(hotelRepo.count())
                .totalUsers(userRepo.countByRole(User.Role.USER))
                .totalRevenue(bookingRepo.getTotalRevenue() != null ? bookingRepo.getTotalRevenue() : 0)
                .build();
    }
}

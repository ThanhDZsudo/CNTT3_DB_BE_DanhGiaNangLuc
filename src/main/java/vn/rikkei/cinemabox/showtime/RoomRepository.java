package vn.rikkei.cinemabox.showtime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {
    @Query("SELECT COUNT(s) FROM Showtime s WHERE s.room.id = :roomId")
    long countShowtimesByRoomId(@Param("roomId") Long roomId);
}



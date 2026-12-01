package vn.rikkei.cinemabox.showtime;

import org.springframework.stereotype.Service;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;

@Service
public class RoomService {
    private final RoomRepository roomRepository;

    public RoomService(RoomRepository roomRepository) {
        this.roomRepository = roomRepository;
    }

    public RoomResponse getRoomById(Long id) {
        Room room = roomRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Room not found with id: " + id));
        long showtimeCount = roomRepository.countShowtimesByRoomId(id); 
        return new RoomResponse(room.getId(), room.getName(), room.getTotalSeats(), (int) showtimeCount);
    }
}

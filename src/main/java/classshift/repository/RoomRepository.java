package classshift.repository;

import classshift.model.Room;

import java.util.List;

/**
 * Saves new entries or replaces the entry with the same ID. Saving null is rejected.
 * A missing ID returns null. List queries return a new list, empty if nothing matches.
 */
public interface RoomRepository {
    void save(Room room);

    Room findById(String id);

    List<Room> findAll();
}

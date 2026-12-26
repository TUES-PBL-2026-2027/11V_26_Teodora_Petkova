package classshift.model;

public class Room {
    private String id;
    private String name;

    public Room(String id, String name) {
        EntityId.validate(id);
        if (name.isBlank()) {
            throw new IllegalArgumentException("Room name must not be blank");
        }
        this.id = id;
        this.name = name;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Room)) {
            return false;
        }
        Room other = (Room) obj;
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Room[id=" + id + ", name=" + name + "]";
    }
}

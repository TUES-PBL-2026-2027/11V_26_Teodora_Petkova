package classshift.model;

public class Subject {
    private String id;
    private String name;

    public Subject(String id, String name) {
        EntityId.validate(id);
        if (name.isBlank()) {
            throw new IllegalArgumentException("Subject name must not be blank");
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
        if (!(obj instanceof Subject)) {
            return false;
        }
        Subject other = (Subject) obj;
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Subject[id=" + id + ", name=" + name + "]";
    }
}

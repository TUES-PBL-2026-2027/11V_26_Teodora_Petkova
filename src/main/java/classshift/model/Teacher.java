package classshift.model;

public class Teacher {
    private String id;
    private String name;

    public Teacher(String id, String name) {
        EntityId.validate(id);
        if (name.isBlank()) {
            throw new IllegalArgumentException("Teacher name must not be blank");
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
        if (!(obj instanceof Teacher)) {
            return false;
        }
        Teacher other = (Teacher) obj;
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "Teacher[id=" + id
                + ", name=" + name + "]";
    }
}

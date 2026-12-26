package classshift.model;

// Shared identifier rules for all entities with a String ID.
class EntityId {
    static void validate(String id) {
        if (!id.matches("[\\p{L}0-9]+(?:[-_][\\p{L}0-9]+)*") || id.matches("0+")) {
            throw new IllegalArgumentException("Invalid entity ID");
        }
    }
}

package g08.room;

import java.util.*;

public class Room {
    final int id;
    String name;
    String passwordHash;            // null = phong cong khai
    String owner;                   // mat ket noi KHONG lam mat quyen chu
    final Set<String> members = new LinkedHashSet<>();
    final Set<String> invited = new HashSet<>();
    final Map<String, Long> mutedUntil = new HashMap<>();

    Room(int id, String name, String passwordHash, String owner) {
        this.id = id;
        this.name = name;
        this.passwordHash = passwordHash;
        this.owner = owner;
    }

    public int id() { return id; }
    public String name() { return name; }
    public String owner() { return owner; }
    public boolean locked() { return passwordHash != null; }
    public Set<String> members() { return Collections.unmodifiableSet(new LinkedHashSet<>(members)); }
}

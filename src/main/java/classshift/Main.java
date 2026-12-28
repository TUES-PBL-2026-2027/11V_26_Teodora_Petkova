package classshift;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseConfig;

import java.time.Clock;

public class Main {
    public static void main(String[] args) {
        if (args.length == 1 && "--postgres".equals(args[0])) {
            ConnectionFactory connections = new ConnectionFactory(DatabaseConfig.fromEnvironment());
            JdbcApplication app = new JdbcApplication(connections, Clock.systemDefaultZone());
            System.out.println("Weekly lessons in PostgreSQL: " + app.getLessons().findAll().size());
            return;
        }
        System.out.println("ClassShift is running.");
    }
}

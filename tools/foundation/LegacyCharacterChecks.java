import com.google.gson.GsonBuilder;
import com.rs.Settings;
import com.rs.cache.Cache;
import com.rs.db.WorldDB;
import com.rs.game.model.entity.player.Player;
import com.rs.lib.file.JsonFileManager;
import com.rs.lib.game.Item;
import com.rs.lib.model.Account;
import com.rs.lib.json.DateAdapter;
import java.util.Date;

class LegacyCharacterChecks {
    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !(args[0].equals("write") || args[0].equals("read")))
            throw new IllegalArgumentException("Choose write with the original jar, then read with the updated jar.");
        if (!Boolean.getBoolean("darkan.singlePlayer") || System.getProperty("darkan.save.path") == null)
            throw new IllegalArgumentException("Use single-player mode and an explicit disposable save path.");
        JsonFileManager.setGSON(new GsonBuilder().registerTypeAdapter(Date.class, new DateAdapter()).create());
        Settings.loadConfig();
        Cache.init(Settings.getConfig().getCachePath());
        if (args[0].equals("write")) {
            Player player = new Player(new Account("legacytest"));
            player.getSkills().setXp(8, 12345);
            player.getInventory().getItems().set(0, new Item(995, 12345));
            WorldDB.getPlayers().saveSync(player);
            System.out.println("PASS: original release wrote disposable legacy character");
        } else {
            WorldDB.getPlayers().getByUsernameForLogin("legacytest", result -> {
                Player player = result.player();
                if (result.loadError() || player == null || player.getSkills().getXp(8) != 12345
                    || player.getInventory().getItems().get(0).getAmount() != 12345)
                    throw new AssertionError("Legacy character did not preserve XP and inventory");
                WorldDB.getPlayers().saveSync(player);
                System.out.println("PASS: updated login loader preserved legacy identity, XP and inventory and saved successfully");
            });
        }
    }
}

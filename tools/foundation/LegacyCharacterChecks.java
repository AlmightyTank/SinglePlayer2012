import com.google.gson.GsonBuilder;
import com.rs.Settings;
import com.rs.cache.Cache;
import com.rs.db.WorldDB;
import com.rs.game.model.entity.player.Player;
import com.rs.lib.file.JsonFileManager;
import com.rs.lib.game.Item;
import com.rs.lib.model.Account;
import com.rs.lib.json.DateAdapter;
import com.rs.engine.quest.Quest;
import com.google.gson.JsonObject;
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
            player.getBank().getBankTabs()[0] = new Item[]{new Item(1511, 20)};
            player.getEquipment().setNoPluginTrigger(3, new Item(1277, 1));
            // Seed persisted quest progress without invoking gameplay or awarding rewards.
            var gson = new GsonBuilder().registerTypeAdapter(Date.class, new DateAdapter()).create();
            JsonObject record = gson.toJsonTree(player).getAsJsonObject();
            record.getAsJsonObject("questManager").getAsJsonObject("questStages")
                .addProperty(Integer.toString(Quest.COOKS_ASSISTANT.getId()), 1);
            player = gson.fromJson(record, Player.class);
            WorldDB.getPlayers().saveSync(player);
        }
            WorldDB.getPlayers().getByUsernameForLogin("legacytest", result -> {
                Player player = result.player();
                if (result.loadError() || player == null || player.getSkills().getXp(8) != 12345
                    || player.getInventory().getItems().get(0).getId() != 995
                    || player.getInventory().getItems().get(0).getAmount() != 12345
                    || player.getBank().getItem(1511).getAmount() != 20
                    || player.getEquipment().getId(3) != 1277
                    || player.getQuestManager().getStage(Quest.COOKS_ASSISTANT) != 1)
                    throw new AssertionError("Legacy character did not preserve XP, inventory, bank, equipment and quest progress");
                WorldDB.getPlayers().saveSync(player);
                System.out.println("PASS: login loader preserved legacy identity, XP, inventory, bank, equipment and quest progress");
            });
    }
}

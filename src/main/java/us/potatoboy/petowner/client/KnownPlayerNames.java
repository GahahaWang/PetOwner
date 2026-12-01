package us.potatoboy.petowner.client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers the names of players whose UUIDs cannot be looked up through Mojang
 * (offline-mode servers, Floodgate players, ...), learned from the server's player list.
 */
final class KnownPlayerNames {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("petowner_names.json");
	private static final Map<UUID, String> NAMES = new ConcurrentHashMap<>();

	private KnownPlayerNames() {
	}

	/** Only Mojang accounts have version 4 UUIDs; anything else can't be resolved by the session server. */
	static boolean isMojangUuid(UUID uuid) {
		return uuid.version() == 4;
	}

	static Optional<String> get(UUID uuid) {
		return Optional.ofNullable(NAMES.get(uuid));
	}

	/** Records every non-Mojang player currently in the player list, saving if anything changed. */
	static void recordOnlinePlayers(ClientPacketListener connection) {
		boolean changed = false;
		for (PlayerInfo info : connection.getOnlinePlayers()) {
			GameProfile profile = info.getProfile();
			if (!isMojangUuid(profile.id()) && !profile.name().equals(NAMES.put(profile.id(), profile.name()))) {
				changed = true;
			}
		}

		if (changed) {
			Map<String, String> snapshot = new TreeMap<>();
			NAMES.forEach((id, name) -> snapshot.put(id.toString(), name));
			Util.ioPool().execute(() -> save(snapshot));
		}
	}

	static void load() {
		if (!Files.exists(FILE)) return;

		try {
			JsonObject json = JsonParser.parseString(Files.readString(FILE, StandardCharsets.UTF_8)).getAsJsonObject();
			for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
				NAMES.put(UUID.fromString(entry.getKey()), entry.getValue().getAsString());
			}
		} catch (IOException | RuntimeException e) {
			PetOwnerClient.LOGGER.warn("Failed to read {}", FILE, e);
		}
	}

	private static synchronized void save(Map<String, String> snapshot) {
		JsonObject json = new JsonObject();
		snapshot.forEach(json::addProperty);

		try {
			Path tmp = FILE.resolveSibling(FILE.getFileName() + ".tmp");
			Files.writeString(tmp, new GsonBuilder().setPrettyPrinting().create().toJson(json), StandardCharsets.UTF_8);
			Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			PetOwnerClient.LOGGER.warn("Failed to write {}", FILE, e);
		}
	}
}

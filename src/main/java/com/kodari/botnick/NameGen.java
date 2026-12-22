package com.kodari.botnick;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
final class NameGen {
private static final List<String> WORDS = Arrays.asList(
"Shadow", "Ninja", "Pixel", "Frost", "Blaze", "Storm", "Ghost", "Viper", "Rogue", "Titan",
"Nova", "Turbo", "Echo", "Raven", "Falcon", "Wolf", "Tiger", "Ender", "Void", "Lava",
"Thunder", "Swift", "Cyber", "Dark", "Crimson", "Savage", "Panda", "Fox", "Dragon", "Reaper",
"Amber", "Arctic", "Ash", "Astral", "Aurora", "Azure", "Bandit", "Berry", "Birch", "Bison",
"Bolt", "Boulder", "Breeze", "Brook", "Canyon", "Carbon", "Cedar", "Cherry", "Cloud", "Cobalt",
"Comet", "Copper", "Coral", "Cosmic", "Crow", "Crystal", "Dawn", "Delta", "Desert", "Dusk",
"Eagle", "Earth", "Emerald", "Ember", "Falconer", "Fern", "Flame", "Flint", "Flurry", "Forest",
"Glacier", "Glimmer", "Gold", "Granite", "Hawk", "Hazel", "Hollow", "Hunter", "Ice", "Indigo",
"Iron", "Ivory", "Jade", "Jet", "Juniper", "Kestrel", "Knight", "Lagoon", "Leaf", "Lemon",
"Light", "Lunar", "Lynx", "Maple", "Marble", "Meadow", "Meteor", "Midnight", "Mint", "Misty",
"Moon", "Moss", "Mountain", "Nebula", "Neon", "Night", "North", "Oak", "Ocean", "Olive",
"Onyx", "Opal", "Orbit", "Orchid", "Otter", "Owl", "Pearl", "Phoenix", "Pine", "Plasma",
"Polar", "Quartz", "Rain", "Ranger", "River", "Robin", "Rocket", "Rose", "Ruby", "Rune",
"Sage", "Sand", "Sapphire", "Scarlet", "Scout", "Shade", "Silver", "Sky", "Solar", "Spark",
"Sparrow", "Spirit", "Spruce", "Star", "Steel", "Stone", "Summit", "Sun", "Talon", "Tempest",
"Thorn", "Tide", "Timber", "Topaz", "Trail", "Vale", "Velvet", "Violet", "Vortex", "Whisper",
"Willow", "Winter", "Wisp", "Zephyr", "Aero", "Arrow", "Aspen", "Atlas", "Badger", "Beacon",
"Blizzard", "Bloom", "Brave", "Bright", "Brooklyn", "Cinder", "Clover", "Crater", "Dash", "Drift",
"Dune", "Dust", "Fable", "Fang", "Feather", "Firefly", "Flare", "Flash", "Flora", "Galaxy",
"Gale", "Garnet", "Glade", "Grove", "Harbor", "Harmony", "Horizon", "Iris", "Jasper", "Kite",
"Lake", "Legend", "Lotus", "Mango", "Maverick", "Mirage", "Moth", "Nectar", "Noble", "Obsidian",
"Paws", "Petal", "Pioneer", "Prism", "Quill", "Ridge", "Ripple", "Rust", "Seeker", "Shiver",
"Snow", "Solstice", "Spectrum", "Sprout", "Stellar", "Strider", "Sundance", "Venture", "Wild", "Zenith");
private static final List<String> TAILS = Arrays.asList(
"MC", "PvP", "YT", "XD", "GG", "Pro", "TV", "HD", "Boy", "Girl", "King", "Lord", "Gamer", "Craft",
"Ace", "Arc", "Arrow", "Bear", "Blade", "Bloom", "Bolt", "Byte", "Cat", "Claw", "Code", "Dash",
"Dawn", "Dream", "Dust", "Edge", "Eye", "Fang", "Fire", "Flame", "Fox", "Frost", "Gem", "Glow",
"Heart", "Hex", "Hunter", "Ice", "Jet", "Knight", "Leaf", "Light", "Lion", "Moon", "Nova", "Owl",
"Paw", "Pixel", "Quest", "Ray", "Rider", "Rune", "Sky", "Spark", "Star", "Storm", "Sword", "Wave",
"Wind", "Wolf", "Zero");
private static final List<String> ADJECTIVES = Arrays.asList("Silent", "Dark", "Swift", "Iron", "Molten", "Wild", "Brave", "Frosty", "Ancient", "Golden", "Lunar", "Crimson", "Hidden", "Misty", "Neon", "Gentle", "Scarlet", "Silver", "Solar", "Arctic");
private static final List<String> NOUNS = Arrays.asList("Hunter", "Wolf", "Knight", "Shadow", "Falcon", "Fox", "Dragon", "Raven", "Panda", "Tiger", "Viper", "Owl", "Spirit", "Comet", "Blaze", "Ranger", "Ghost", "Phoenix", "Storm", "Star");
private static final String LETTERS = "abcdefghijklmnopqrstuvwxyz";
private NameGen() {
}
static String random(int min, int max, Set<String> takenLower) {
ThreadLocalRandom r = ThreadLocalRandom.current();
min = Math.max(4, Math.min(min, 16));
max = Math.max(min, Math.min(max, 16));
for (int attempt = 0; attempt < 200; attempt++) {
String name = build(r);
if (name.length() > max) name = name.substring(0, max);
if (name.length() < min) continue;
if (!takenLower.contains(name.toLowerCase(Locale.ROOT))) return name;
}
StringBuilder sb = new StringBuilder();
for (int attempt = 0; attempt < 500; attempt++) {
sb.setLength(0);
for (int i = 0; i < max; i++) sb.append(LETTERS.charAt(r.nextInt(LETTERS.length())));
if (!takenLower.contains(sb.toString())) return sb.toString();
}
for (long i = 0; i <= takenLower.size(); i++) {
String suffix = Long.toString(i, 36);
if (suffix.length() > max) break;
String candidate = "0".repeat(max - suffix.length()) + suffix;
if (!takenLower.contains(candidate)) return candidate;
}
throw new IllegalStateException("No unique bot nick is available within the configured length");
}
private static String build(ThreadLocalRandom r) {
String a = WORDS.get(r.nextInt(WORDS.size()));
switch (r.nextInt(7)) {
case 0:
return a + WORDS.get(r.nextInt(WORDS.size()));
case 1:
return a + "_" + WORDS.get(r.nextInt(WORDS.size()));
case 2:
return a + r.nextInt(2, 100);
case 3:
return a + TAILS.get(r.nextInt(TAILS.size()));
case 4:
return "xX" + a + "Xx";
case 5:
return ADJECTIVES.get(r.nextInt(ADJECTIVES.size())) + NOUNS.get(r.nextInt(NOUNS.size()));
default:
return a + "_" + TAILS.get(r.nextInt(TAILS.size())) + r.nextInt(1, 10);
}
}

   private static final List<String> EXTRA_NAMES = List.of(
      "AshValkyrie", "BlightFox", "CinderWolf", "CobaltLynx", "DuskRaven", "EmberStag",
      "FableHawk", "GloomBear", "HollowCrow", "IronHare", "JadeViper", "KestrelArc",
      "LunarMoth", "MireJackal", "NetherOwl", "OnyxDrake", "PaleFalcon", "QuartzStoat",
      "RiftBadger", "SableKite", "ThornWren", "UmbraFox", "VesperElk", "WardenOrca",
      "XenonJay", "YewMarten", "ZephyrPuma", "AlderFinch", "BrineSeal", "CloverVole",
      "DriftNewt", "EbonSwift", "FlintGoshawk", "GaleOsprey", "HazePipit", "IvoryTern",
      "JetShrike", "Kelp Heron", "LarkSpire", "MossCurlew", "NocturnePip", "OchreRail",
      "PeatSnipe", "QuillBittern", "ReedEgret", "SiltAvocet", "TundraSkua", "ValePlover",
      "WoldLapwing", "XericBunting", "YarrowSiskin", "ZenithMerlin", "AmberGyr", "BasaltRook",
      "CairnMagpie", "DeltaStarling", "EstuaryGull", "FjordAuk", "GlacierPuffin", "HeathLoon"
   ).stream().map(s -> s.replace(" ", "")).toList();
}

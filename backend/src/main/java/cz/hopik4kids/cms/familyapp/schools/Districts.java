package cz.hopik4kids.cms.familyapp.schools;

import java.util.Locale;
import java.util.Map;

/**
 * Czech districts (okresy) by LAU code, as in the register's "Území" column. Static, the codes don't change
 * (source: {@code GET https://isv.gov.cz/rssz/api/v1/lov/okres}). The register
 * puts Prague schools into its ten administrative districts CZ0101..CZ010A; they all map to CZ0100, so
 * Prague is one city in the app.
 */
public final class Districts {

    public static final String PRAGUE = "CZ0100";

    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("CZ0100", "Hlavní město Praha"),
            Map.entry("CZ0201", "Benešov"),
            Map.entry("CZ0202", "Beroun"),
            Map.entry("CZ0203", "Kladno"),
            Map.entry("CZ0204", "Kolín"),
            Map.entry("CZ0205", "Kutná Hora"),
            Map.entry("CZ0206", "Mělník"),
            Map.entry("CZ0207", "Mladá Boleslav"),
            Map.entry("CZ0208", "Nymburk"),
            Map.entry("CZ0209", "Praha-východ"),
            Map.entry("CZ020A", "Praha-západ"),
            Map.entry("CZ020B", "Příbram"),
            Map.entry("CZ020C", "Rakovník"),
            Map.entry("CZ0311", "České Budějovice"),
            Map.entry("CZ0312", "Český Krumlov"),
            Map.entry("CZ0313", "Jindřichův Hradec"),
            Map.entry("CZ0314", "Písek"),
            Map.entry("CZ0315", "Prachatice"),
            Map.entry("CZ0316", "Strakonice"),
            Map.entry("CZ0317", "Tábor"),
            Map.entry("CZ0321", "Domažlice"),
            Map.entry("CZ0322", "Klatovy"),
            Map.entry("CZ0323", "Plzeň-město"),
            Map.entry("CZ0324", "Plzeň-jih"),
            Map.entry("CZ0325", "Plzeň-sever"),
            Map.entry("CZ0326", "Rokycany"),
            Map.entry("CZ0327", "Tachov"),
            Map.entry("CZ0411", "Cheb"),
            Map.entry("CZ0412", "Karlovy Vary"),
            Map.entry("CZ0413", "Sokolov"),
            Map.entry("CZ0421", "Děčín"),
            Map.entry("CZ0422", "Chomutov"),
            Map.entry("CZ0423", "Litoměřice"),
            Map.entry("CZ0424", "Louny"),
            Map.entry("CZ0425", "Most"),
            Map.entry("CZ0426", "Teplice"),
            Map.entry("CZ0427", "Ústí nad Labem"),
            Map.entry("CZ0511", "Česká Lípa"),
            Map.entry("CZ0512", "Jablonec nad Nisou"),
            Map.entry("CZ0513", "Liberec"),
            Map.entry("CZ0514", "Semily"),
            Map.entry("CZ0521", "Hradec Králové"),
            Map.entry("CZ0522", "Jičín"),
            Map.entry("CZ0523", "Náchod"),
            Map.entry("CZ0524", "Rychnov nad Kněžnou"),
            Map.entry("CZ0525", "Trutnov"),
            Map.entry("CZ0531", "Chrudim"),
            Map.entry("CZ0532", "Pardubice"),
            Map.entry("CZ0533", "Svitavy"),
            Map.entry("CZ0534", "Ústí nad Orlicí"),
            Map.entry("CZ0631", "Havlíčkův Brod"),
            Map.entry("CZ0632", "Jihlava"),
            Map.entry("CZ0633", "Pelhřimov"),
            Map.entry("CZ0634", "Třebíč"),
            Map.entry("CZ0635", "Žďár nad Sázavou"),
            Map.entry("CZ0641", "Blansko"),
            Map.entry("CZ0642", "Brno-město"),
            Map.entry("CZ0643", "Brno-venkov"),
            Map.entry("CZ0644", "Břeclav"),
            Map.entry("CZ0645", "Hodonín"),
            Map.entry("CZ0646", "Vyškov"),
            Map.entry("CZ0647", "Znojmo"),
            Map.entry("CZ0711", "Jeseník"),
            Map.entry("CZ0712", "Olomouc"),
            Map.entry("CZ0713", "Prostějov"),
            Map.entry("CZ0714", "Přerov"),
            Map.entry("CZ0715", "Šumperk"),
            Map.entry("CZ0721", "Kroměříž"),
            Map.entry("CZ0722", "Uherské Hradiště"),
            Map.entry("CZ0723", "Vsetín"),
            Map.entry("CZ0724", "Zlín"),
            Map.entry("CZ0801", "Bruntál"),
            Map.entry("CZ0802", "Frýdek-Místek"),
            Map.entry("CZ0803", "Karviná"),
            Map.entry("CZ0804", "Nový Jičín"),
            Map.entry("CZ0805", "Opava"),
            Map.entry("CZ0806", "Ostrava-město")
    );

    private Districts() {
    }

    /** Code the city key is built from: Prague's administrative districts collapse into CZ0100. */
    public static String key(String code) {
        String c = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        return c.startsWith("CZ010") ? PRAGUE : c;
    }

    /** District name; the code itself when unknown (never blank, the app shows it next to the city). */
    public static String name(String code) {
        String key = key(code);
        return NAMES.getOrDefault(key, key.isEmpty() ? "?" : key);
    }
}

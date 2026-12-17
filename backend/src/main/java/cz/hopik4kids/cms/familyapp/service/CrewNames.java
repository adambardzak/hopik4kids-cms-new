package cz.hopik4kids.cms.familyapp.service;

import java.util.List;

/** The only crew names a family can pick (no free text: nothing to moderate). */
public final class CrewNames {

    public static final List<String> ALL = List.of(
            "Rychlí ježci", "Odvážné sovy", "Veselí medvědi", "Bystré veverky", "Skákající klokani",
            "Statečné lišky", "Hbité ještěrky", "Silní tygři", "Zvídaví mývalové", "Dupající sloni",
            "Létající draci", "Usměvavé žirafy", "Šikovní bobři", "Mrštné vydry", "Neúnavní koníci",
            "Rozesmátí delfíni", "Divocí vlci", "Pilné včelky", "Hopsající žabky", "Bájní jednorožci",
            "Odvážní lvi", "Noční netopýři", "Barevní papoušci", "Svižní gepardi", "Hraví tučňáci",
            "Chytré opičky", "Klidné želvy", "Lesní skřítci", "Hopíkovi kamarádi", "Jarní vlaštovky");

    private CrewNames() {
    }
}

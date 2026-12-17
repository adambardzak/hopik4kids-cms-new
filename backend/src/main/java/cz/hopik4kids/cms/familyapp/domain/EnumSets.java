package cz.hopik4kids.cms.familyapp.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** Sets of enum values stored comma-separated in one column (challenge audiences and workout types). */
public final class EnumSets {

    private EnumSets() {
    }

    abstract static class Base<E extends Enum<E>> implements AttributeConverter<Set<E>, String> {

        private final Class<E> type;

        Base(Class<E> type) {
            this.type = type;
        }

        @Override
        public String convertToDatabaseColumn(Set<E> values) {
            if (values == null || values.isEmpty()) {
                return null;
            }
            return EnumSet.copyOf(values).stream().map(Enum::name).collect(Collectors.joining(","));
        }

        @Override
        public Set<E> convertToEntityAttribute(String column) {
            if (column == null || column.isBlank()) {
                return null;
            }
            return Arrays.stream(column.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                    .map(s -> Enum.valueOf(type, s)).collect(Collectors.toCollection(() -> EnumSet.noneOf(type)));
        }
    }

    @Converter
    public static class ProfileKinds extends Base<ProfileKind> {
        public ProfileKinds() {
            super(ProfileKind.class);
        }
    }

    @Converter
    public static class WorkoutTypes extends Base<WorkoutType> {
        public WorkoutTypes() {
            super(WorkoutType.class);
        }
    }
}

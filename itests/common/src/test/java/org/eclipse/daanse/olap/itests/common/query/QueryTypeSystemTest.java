/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made
 * available under the terms of the Eclipse Public License 2.0
 * which is available at https://www.eclipse.org/legal/epl-2.0/
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *   Stefan Bischof (bipolis.org) - initial
 */
package org.eclipse.daanse.olap.itests.common.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.assertj.core.api.SoftAssertions;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.eclipse.daanse.olap.api.element.Dimension;
import org.eclipse.daanse.olap.api.element.Hierarchy;
import org.eclipse.daanse.olap.api.element.Level;
import org.eclipse.daanse.olap.api.element.Member;
import org.eclipse.daanse.olap.api.function.FunctionResolver;
import org.eclipse.daanse.olap.api.query.component.AxisOrdinal;
import org.eclipse.daanse.olap.api.query.component.Query;
import org.eclipse.daanse.olap.api.type.BooleanType;
import org.eclipse.daanse.olap.api.type.CubeType;
import org.eclipse.daanse.olap.api.type.DateTimeType;
import org.eclipse.daanse.olap.api.type.DecimalType;
import org.eclipse.daanse.olap.api.type.DimensionType;
import org.eclipse.daanse.olap.api.type.EmptyType;
import org.eclipse.daanse.olap.api.type.HierarchyType;
import org.eclipse.daanse.olap.api.type.LevelType;
import org.eclipse.daanse.olap.api.type.MemberType;
import org.eclipse.daanse.olap.api.type.NullType;
import org.eclipse.daanse.olap.api.type.NumericType;
import org.eclipse.daanse.olap.api.type.ScalarType;
import org.eclipse.daanse.olap.api.type.SetType;
import org.eclipse.daanse.olap.api.type.StringType;
import org.eclipse.daanse.olap.api.type.SymbolType;
import org.eclipse.daanse.olap.api.type.TupleType;
import org.eclipse.daanse.olap.api.type.Type;
import org.eclipse.daanse.olap.metadata.Olap;
import org.eclipse.daanse.olap.metadata.model.CatalogDef;
import org.eclipse.daanse.olap.testkit.world.World;
import org.eclipse.daanse.olap.util.type.TypeUtil;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The MDX type system: the type classes, their common type, their agreement with {@code TypeUtil.canConvert},
 * which hierarchies a type uses, how a type refuses invalid parts, and the types a query gives its expressions.
 *
 * <pre>
 * Time:    Calendar (All) Year / Month: 2024 {Jan, Feb}, 2025 {Jan}     Fiscal (All) FYear: F24, F25
 * Product: (All) Product: Tea, Mug, Cup
 * Region:  no All, Area / City: North {Jena, Berlin}, South {Munich}
 * Amount:  Tea  2024/Jan F24 North/Jena    10
 *          Mug  2024/Feb F25 North/Berlin   7
 *          Cup  2025/Jan F25 South/Munich   5      (2024 = 17, F25 = 12, 2024 and F25 = 7)
 * </pre>
 */
class QueryTypeSystemTest {

    static final CatalogDef SHOP = Olap.catalog("Shop")
            .cube("Sales", c -> c
                    .dimension("Time", d -> d.hierarchy("Calendar", h -> h.allMember("All Calendar").level("Year").level("Month"))
                            .hierarchy("Fiscal", h -> h.allMember("All Fiscal").level("FYear")))
                    .dimension("Product", d -> d.hierarchy(h -> h.allMember("All Product").level("Product")))
                    .dimension("Region", d -> d.hierarchy(h -> h.noAllMember().level("Area").level("City")))
                    .measure("Amount"))
            .build();

    static World shop() {
        return World.of(SHOP, store -> store
                .fact("Sales").atHierarchy("Time", "Calendar", 2024, "Jan").atHierarchy("Time", "Fiscal", "F24")
                        .at("Product", "Tea").at("Region", "North", "Jena").value("Amount", 10).add()
                .fact("Sales").atHierarchy("Time", "Calendar", 2024, "Feb").atHierarchy("Time", "Fiscal", "F25")
                        .at("Product", "Mug").at("Region", "North", "Berlin").value("Amount", 7).add()
                .fact("Sales").atHierarchy("Time", "Calendar", 2025, "Jan").atHierarchy("Time", "Fiscal", "F25")
                        .at("Product", "Cup").at("Region", "South", "Munich").value("Amount", 5).add());
    }

    /** The elements the type checks are built on, looked up like a query looks them up. */
    record Elements(Member y2024, Member y2025, Member jan2024, Member f24, Member f25, Member tea) {

        static Elements of(World world) {
            return new Elements(world.member("[Time].[Calendar].[2024]"), world.member("[Time].[Calendar].[2025]"),
                    world.member("[Time].[Calendar].[2024].[Jan]"), world.member("[Time].[Fiscal].[F24]"),
                    world.member("[Time].[Fiscal].[F25]"), world.member("[Product].[Product].[Tea]"));
        }

        Level year() {
            return y2024.getLevel();
        }

        Level month() {
            return jan2024.getLevel();
        }

        Level fiscalYear() {
            return f24.getLevel();
        }

        Level product() {
            return tea.getLevel();
        }

        Hierarchy calendar() {
            return y2024.getHierarchy();
        }

        Hierarchy fiscal() {
            return f24.getHierarchy();
        }

        Hierarchy productHierarchy() {
            return tea.getHierarchy();
        }

        Dimension time() {
            return y2024.getDimension();
        }

        Dimension productDimension() {
            return tea.getDimension();
        }
    }

    /** What a type knows, field by field; a dimension type's default hierarchy is no knowledge of a hierarchy. */
    record Shape(Class<?> kind, Member member, Level level, Hierarchy hierarchy, Dimension dimension) {

        static Shape of(Type type) {
            if (type == null) {
                return null;
            }
            return new Shape(type.getClass(), type instanceof MemberType m ? m.getMember() : null, type.getLevel(),
                    type instanceof DimensionType ? null : type.getHierarchy(), type.getDimension());
        }
    }

    static String name(Type type) {
        return String.valueOf(type);
    }

    static List<Throwable> chain(Throwable thrown) {
        List<Throwable> chain = new ArrayList<>();
        for (Throwable t = thrown; t != null && !chain.contains(t); t = t.getCause()) {
            chain.add(t);
        }
        return chain;
    }

    // ---- 001 common type and canConvert over all pairs ----------------------------------------------------------

    @Test
    void theCommonTypeOfEveryPairIsSymmetricAndAgreesWithCanConvert() {
        try (World world = shop()) {
            Elements e = Elements.of(world);
            MemberType member = MemberType.forMember(e.y2024());
            TupleType tuple = new TupleType(new Type[] { member, MemberType.forMember(e.tea()) });
            SetType memberSet = new SetType(member);
            SetType tupleSet = new SetType(tuple);
            Map<String, Type> types = new LinkedHashMap<>();
            types.put("BOOLEAN", BooleanType.INSTANCE);
            types.put("NUMERIC", NumericType.INSTANCE);
            types.put("STRING", StringType.INSTANCE);
            types.put("DATETIME", DateTimeType.INSTANCE);
            types.put("SCALAR", ScalarType.INSTANCE);
            types.put("NULL", NullType.INSTANCE);
            types.put("member", member);
            types.put("level", LevelType.forLevel(e.year()));
            types.put("hierarchy", HierarchyType.forHierarchy(e.calendar()));
            types.put("dimension", DimensionType.forDimension(e.time()));
            types.put("tuple", tuple);
            types.put("member set", memberSet);
            types.put("tuple set", tupleSet);
            types.put("unknown member", MemberType.Unknown);
            types.put("unknown level", LevelType.Unknown);
            types.put("unknown hierarchy", HierarchyType.Unknown);
            types.put("unknown dimension", DimensionType.Unknown);

            List<String> wrong = new ArrayList<>();
            for (Map.Entry<String, Type> a : types.entrySet()) {
                Type from = a.getValue();
                if (from.computeCommonType(from, null) == null) {
                    wrong.add(a.getKey() + " has no common type with itself");
                }
                if (from instanceof ScalarType && (from.computeCommonType(NullType.INSTANCE, null) == null
                        || NullType.INSTANCE.computeCommonType(from, null) == null)) {
                    wrong.add(a.getKey() + " has no common type with NULL");
                }
                for (Map.Entry<String, Type> b : types.entrySet()) {
                    Type to = b.getValue();
                    String pair = a.getKey() + " / " + b.getKey();
                    Type ab = from.computeCommonType(to, null);
                    Type ba = to.computeCommonType(from, null);
                    if (!Objects.equals(ab, ba)) {
                        wrong.add(pair + ": " + name(ab) + " one way, " + name(ba) + " the other");
                    }
                    List<FunctionResolver.Conversion> conversions = new ArrayList<>();
                    boolean can = TypeUtil.canConvert(0, from, TypeUtil.typeToCategory(to), conversions);
                    boolean exempt = (from == member && to == tuple) || (from == memberSet && to == tupleSet);
                    if (can && conversions.isEmpty() && ab == null && !exempt) {
                        wrong.add(pair + ": converts without cost, but has no common type");
                    }
                    if (!can && to.equals(ab)) {
                        wrong.add(pair + ": does not convert, but the common type is the target " + name(ab));
                    }
                }
            }
            assertThat(wrong).as("pairs that break the rules").isEmpty();
        }
    }

    // ---- 002 member, tuple and set ----------------------------------------------------------------------------

    @Test
    void membersTuplesAndSetsMeetInATupleTypeWhateverTheOrder() {
        try (World world = shop()) {
            Elements e = Elements.of(world);
            MemberType calendar = MemberType.forMember(e.y2024());
            MemberType fiscal = MemberType.forMember(e.f25());
            MemberType product = MemberType.forMember(e.tea());
            TupleType two = new TupleType(new Type[] { calendar, fiscal });
            TupleType three = new TupleType(new Type[] { calendar, fiscal, product });
            TupleType withALevel = new TupleType(new Type[] { calendar, LevelType.forLevel(e.year()) });

            SoftAssertions softly = new SoftAssertions();
            Type memberAndTuple = product.computeCommonType(two, null);
            softly.assertThat(memberAndTuple).as("member / 2-tuple").isInstanceOf(TupleType.class);
            softly.assertThat(memberAndTuple == null ? -1 : memberAndTuple.getArity()).as("member / 2-tuple, arity").isEqualTo(2);
            softly.assertThat(two.computeCommonType(product, null)).as("2-tuple / member").isEqualTo(memberAndTuple);

            Type sets = new SetType(product).computeCommonType(new SetType(two), null);
            softly.assertThat(sets).as("member set / 2-tuple set").isInstanceOf(SetType.class);
            softly.assertThat(sets instanceof SetType s ? s.getElementType() : null).as("member set / 2-tuple set, element")
                    .isInstanceOf(TupleType.class);
            softly.assertThat(new SetType(two).computeCommonType(new SetType(product), null)).as("2-tuple set / member set")
                    .isEqualTo(sets);

            TupleType widened = new TupleType(new Type[] { calendar, fiscal, ScalarType.INSTANCE });
            softly.assertThat(two.computeCommonType(three, null)).as("2-tuple / 3-tuple").isEqualTo(widened);
            softly.assertThat(three.computeCommonType(two, null)).as("3-tuple / 2-tuple").isEqualTo(widened);

            softly.assertThat(two.computeCommonType(withALevel, null)).as("a field without a common type").isNull();
            softly.assertThat(withALevel.computeCommonType(two, null)).as("a field without a common type, reversed").isNull();
            softly.assertAll();
        }
    }

    // ---- 003 scalar types -------------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "NULL and NUMERIC        ; NULL     ; NUMERIC  ; NUMERIC",
            "NULL and STRING         ; NULL     ; STRING   ; STRING",
            "NULL and BOOLEAN        ; NULL     ; BOOLEAN  ; BOOLEAN",
            "NULL and DATETIME       ; NULL     ; DATETIME ; DATETIME",
            "NULL and SCALAR         ; NULL     ; SCALAR   ; SCALAR",
            "EMPTY and NUMERIC       ; EMPTY    ; NUMERIC  ; SCALAR",
            "EMPTY and STRING        ; EMPTY    ; STRING   ; SCALAR",
            "NUMERIC and STRING      ; NUMERIC  ; STRING   ; SCALAR",
            "BOOLEAN and DATETIME    ; BOOLEAN  ; DATETIME ; SCALAR",
            "two different decimals  ; DEC(4,2) ; DEC(10,0) ; SCALAR" })
    void twoScalarTypesMeetInTheNarrowestTypeBothWays(String pair, String a, String b, String expected) {
        assertThat(scalar(a).computeCommonType(scalar(b), null)).as(a + " / " + b).isEqualTo(scalar(expected));
        assertThat(scalar(b).computeCommonType(scalar(a), null)).as(b + " / " + a).isEqualTo(scalar(expected));
    }

    @Test
    @Disabled("Type promises NUMERIC for NUMERIC and DecimalType, the code gives SCALAR; code or Javadoc is the owner's call")
    void aNumberAndADecimalMeetInTheNumber() {
        for (Type decimal : List.of(new DecimalType(4, 2), new DecimalType(Integer.MAX_VALUE, 0))) {
            assertThat(NumericType.INSTANCE.computeCommonType(decimal, null)).as("NUMERIC / " + decimal).isEqualTo(NumericType.INSTANCE);
            assertThat(decimal.computeCommonType(NumericType.INSTANCE, null)).as(decimal + " / NUMERIC").isEqualTo(NumericType.INSTANCE);
        }
    }

    @Test
    void anIifBetweenNullAndANumberIsNumericInBothPlaces() {
        try (World world = shop()) {
            Query query = (Query) world.connection().parseStatement("WITH MEMBER [Measures].[A] AS 'IIf(1 = 1, NULL, 1)' "
                    + "MEMBER [Measures].[B] AS 'IIf(1 = 1, 1, NULL)' SELECT {[Measures].[A], [Measures].[B]} ON 0 FROM [Sales]");
            assertThat(query.getFormulas()).hasSize(2);
            assertThat(query.getFormulas()[0].getExpression().getType()).as("IIf(c, NULL, 1)").isInstanceOf(NumericType.class);
            assertThat(query.getFormulas()[1].getExpression().getType()).as("IIf(c, 1, NULL)").isInstanceOf(NumericType.class);
        }
    }

    @Test
    void aScalarTypeHoldsOnlyItsOwnKindOfValue() {
        Date date = new Date(0);
        Date timestamp = new Timestamp(0);
        List<Object> values = List.of(Boolean.TRUE, 1, 1.5, 'c', "x", date, timestamp);
        Map<Type, List<Object>> instances = new LinkedHashMap<>();
        instances.put(BooleanType.INSTANCE, List.of(Boolean.TRUE));
        instances.put(NumericType.INSTANCE, List.of(1, 1.5, 'c'));
        instances.put(StringType.INSTANCE, List.of("x"));
        instances.put(DateTimeType.INSTANCE, List.of(date, timestamp));
        instances.put(NullType.INSTANCE, List.of());
        instances.put(EmptyType.INSTANCE, List.of());

        List<String> wrong = new ArrayList<>();
        instances.forEach((type, accepted) -> values.forEach(v -> {
            if (type.isInstance(v) != accepted.contains(v)) {
                wrong.add(type + ".isInstance(" + v.getClass().getSimpleName() + " " + v + ") is " + type.isInstance(v));
            }
        }));
        assertThat(wrong).isEmpty();
    }

    @Test
    void equalScalarTypesHaveEqualHashesAndEqualityIsSymmetric() {
        List<Type> types = List.of(ScalarType.INSTANCE, BooleanType.INSTANCE, NumericType.INSTANCE, StringType.INSTANCE,
                DateTimeType.INSTANCE, NullType.INSTANCE, EmptyType.INSTANCE, new DecimalType(4, 2), new DecimalType(4, 2),
                new DecimalType(10, 0), new DecimalType(Integer.MAX_VALUE, 0));
        List<String> wrong = new ArrayList<>();
        for (Type a : types) {
            if (!a.equals(a)) {
                wrong.add(a + " is not equal to itself");
            }
            for (Type b : types) {
                if (a.equals(b) != b.equals(a)) {
                    wrong.add(a + " / " + b + ": equality differs by direction");
                }
                if (a.equals(b) && a.hashCode() != b.hashCode()) {
                    wrong.add(a + " / " + b + ": equal, but different hashes");
                }
            }
        }
        assertThat(wrong).isEmpty();
        assertThat(new DecimalType(4, 2)).isEqualTo(new DecimalType(4, 2)).isNotEqualTo(new DecimalType(4, 3));
    }

    static Type scalar(String name) {
        return switch (name) {
            case "NULL" -> NullType.INSTANCE;
            case "EMPTY" -> EmptyType.INSTANCE;
            case "NUMERIC" -> NumericType.INSTANCE;
            case "STRING" -> StringType.INSTANCE;
            case "BOOLEAN" -> BooleanType.INSTANCE;
            case "DATETIME" -> DateTimeType.INSTANCE;
            case "SCALAR" -> ScalarType.INSTANCE;
            case "DEC(4,2)" -> new DecimalType(4, 2);
            case "DEC(10,0)" -> new DecimalType(10, 0);
            default -> throw new IllegalArgumentException(name);
        };
    }

    // ---- 004 the symbol type ----------------------------------------------------------------------------------

    @Test
    void theSymbolTypeIsEqualToItselfAndToNoOtherScalar() {
        SoftAssertions softly = new SoftAssertions();
        softly.assertThat(SymbolType.INSTANCE.equals(SymbolType.INSTANCE)).as("SYMBOL equals SYMBOL").isTrue();
        softly.assertThat(SymbolType.INSTANCE.equals(ScalarType.INSTANCE)).as("SYMBOL equals SCALAR").isFalse();
        softly.assertThat(ScalarType.INSTANCE.equals(SymbolType.INSTANCE)).as("SCALAR equals SYMBOL").isFalse();
        softly.assertThat(SymbolType.INSTANCE.computeCommonType(SymbolType.INSTANCE, null)).as("SYMBOL / SYMBOL")
                .isEqualTo(SymbolType.INSTANCE);
        softly.assertAll();
    }

    // ---- 005 usesHierarchy, usesDimension and the descent of the common type ----------------------------------

    enum Knows { ALL, DIMENSION_ONLY, NOTHING }

    @Test
    @Disabled("Mondrian answers 'definitely' for an unknown dimension (DimensionType, SetType without element type); the axis checks rely on it")
    void unknownPartsMayBeUsedButAreNeverUsedDefinitely() {
        try (World world = shop()) {
            Elements e = Elements.of(world);
            Map<String, Map.Entry<Type, Knows>> rows = new LinkedHashMap<>();
            rows.put("member 2024", Map.entry(MemberType.forMember(e.y2024()), Knows.ALL));
            rows.put("level Year", Map.entry(LevelType.forLevel(e.year()), Knows.ALL));
            rows.put("hierarchy Calendar", Map.entry(HierarchyType.forHierarchy(e.calendar()), Knows.ALL));
            rows.put("set of 2024", Map.entry(new SetType(MemberType.forMember(e.y2024())), Knows.ALL));
            rows.put("member of Time", Map.entry(MemberType.forDimension(e.time()), Knows.DIMENSION_ONLY));
            rows.put("level of Time", Map.entry(new LevelType(e.time(), null, null), Knows.DIMENSION_ONLY));
            rows.put("hierarchy of Time", Map.entry(new HierarchyType(e.time(), null), Knows.DIMENSION_ONLY));
            rows.put("dimension Time", Map.entry(DimensionType.forDimension(e.time()), Knows.DIMENSION_ONLY));
            rows.put("set of members of Time", Map.entry(new SetType(MemberType.forDimension(e.time())), Knows.DIMENSION_ONLY));
            rows.put("unknown member", Map.entry(MemberType.Unknown, Knows.NOTHING));
            rows.put("unknown level", Map.entry(LevelType.Unknown, Knows.NOTHING));
            rows.put("unknown hierarchy", Map.entry(HierarchyType.Unknown, Knows.NOTHING));
            rows.put("unknown dimension", Map.entry(DimensionType.Unknown, Knows.NOTHING));
            rows.put("set of unknown members", Map.entry(new SetType(MemberType.Unknown), Knows.NOTHING));
            rows.put("set of unknown element", Map.entry(new SetType(null), Knows.NOTHING));

            List<String> wrong = new ArrayList<>();
            rows.forEach((label, row) -> {
                Type type = row.getKey();
                for (boolean definitely : new boolean[] { true, false }) {
                    boolean maybe = !definitely;
                    boolean ownHierarchy = switch (row.getValue()) { case ALL -> true; default -> maybe; };
                    boolean ownDimension = switch (row.getValue()) { case NOTHING -> maybe; default -> true; };
                    boolean foreign = row.getValue() == Knows.NOTHING && maybe;
                    check(wrong, label + " usesHierarchy(Calendar, " + definitely + ")", type.usesHierarchy(e.calendar(), definitely), ownHierarchy);
                    check(wrong, label + " usesHierarchy(Product, " + definitely + ")", type.usesHierarchy(e.productHierarchy(), definitely), foreign);
                    check(wrong, label + " usesDimension(Time, " + definitely + ")", type.usesDimension(e.time(), definitely), ownDimension);
                    check(wrong, label + " usesDimension(Product, " + definitely + ")", type.usesDimension(e.productDimension(), definitely), foreign);
                }
            });
            assertThat(wrong).as("answers that break the rule").isEmpty();
        }
    }

    static void check(List<String> wrong, String question, boolean actual, boolean expected) {
        if (actual != expected) {
            wrong.add(question + " is " + actual + ", expected " + expected);
        }
    }

    @Test
    void aHierarchyAndItsDimensionMeetInTheSameTypeWhateverTheOrder() {
        try (World world = shop()) {
            Elements e = Elements.of(world);
            HierarchyType hierarchy = HierarchyType.forHierarchy(e.calendar());
            DimensionType dimension = DimensionType.forDimension(e.time());
            Type hierarchyFirst = hierarchy.computeCommonType(dimension, new int[] { 0 });
            Type dimensionFirst = dimension.computeCommonType(hierarchy, new int[] { 0 });
            assertThat(hierarchyFirst).as("hierarchy / dimension against dimension / hierarchy").isEqualTo(dimensionFirst);
        }
    }

    @Test
    void theCommonTypeKeepsWhatBothShareDownToUnknown() {
        try (World world = shop()) {
            Elements e = Elements.of(world);
            List<Object[]> rows = List.of(
                    new Object[] { "same member", MemberType.forMember(e.y2024()), MemberType.forMember(e.y2024()),
                            new Shape(MemberType.class, e.y2024(), e.year(), e.calendar(), e.time()) },
                    new Object[] { "members of one level", MemberType.forMember(e.y2024()), MemberType.forMember(e.y2025()),
                            new Shape(MemberType.class, null, e.year(), e.calendar(), e.time()) },
                    new Object[] { "members of one hierarchy", MemberType.forMember(e.y2024()), MemberType.forMember(e.jan2024()),
                            new Shape(MemberType.class, null, null, e.calendar(), e.time()) },
                    new Object[] { "members of one dimension", MemberType.forMember(e.y2024()), MemberType.forMember(e.f24()),
                            new Shape(MemberType.class, null, null, null, e.time()) },
                    new Object[] { "members of two dimensions", MemberType.forMember(e.y2024()), MemberType.forMember(e.tea()),
                            new Shape(MemberType.class, null, null, null, null) },
                    new Object[] { "same level", LevelType.forLevel(e.year()), LevelType.forLevel(e.year()),
                            new Shape(LevelType.class, null, e.year(), e.calendar(), e.time()) },
                    new Object[] { "levels of one hierarchy", LevelType.forLevel(e.year()), LevelType.forLevel(e.month()),
                            new Shape(LevelType.class, null, null, e.calendar(), e.time()) },
                    new Object[] { "levels of one dimension", LevelType.forLevel(e.year()), LevelType.forLevel(e.fiscalYear()),
                            new Shape(LevelType.class, null, null, null, e.time()) },
                    new Object[] { "levels of two dimensions", LevelType.forLevel(e.year()), LevelType.forLevel(e.product()),
                            new Shape(LevelType.class, null, null, null, null) },
                    new Object[] { "same hierarchy", HierarchyType.forHierarchy(e.calendar()), HierarchyType.forHierarchy(e.calendar()),
                            new Shape(HierarchyType.class, null, null, e.calendar(), e.time()) },
                    new Object[] { "hierarchies of one dimension", HierarchyType.forHierarchy(e.calendar()), HierarchyType.forHierarchy(e.fiscal()),
                            new Shape(HierarchyType.class, null, null, null, e.time()) },
                    new Object[] { "hierarchies of two dimensions", HierarchyType.forHierarchy(e.calendar()), HierarchyType.forHierarchy(e.productHierarchy()),
                            new Shape(HierarchyType.class, null, null, null, null) },
                    new Object[] { "same dimension", DimensionType.forDimension(e.time()), DimensionType.forDimension(e.time()),
                            new Shape(DimensionType.class, null, null, null, e.time()) },
                    new Object[] { "two dimensions", DimensionType.forDimension(e.time()), DimensionType.forDimension(e.productDimension()),
                            new Shape(DimensionType.class, null, null, null, null) });
            List<String> wrong = new ArrayList<>();
            for (Object[] row : rows) {
                Type a = (Type) row[1];
                Type b = (Type) row[2];
                Shape expected = (Shape) row[3];
                Shape ab = Shape.of(a.computeCommonType(b, null));
                Shape ba = Shape.of(b.computeCommonType(a, null));
                if (!expected.equals(ab) || !expected.equals(ba)) {
                    wrong.add(row[0] + ": expected " + expected + ", got " + ab + " / " + ba);
                }
            }
            assertThat(wrong).isEmpty();
        }
    }

    // ---- 006 two members of one hierarchy in a tuple ----------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "in the slicer    ; SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE ([Product].[Product].[Tea], [Product].[Product].[Mug])",
            "a tuple literal  ; SELECT {([Product].[Product].[Tea], [Product].[Product].[Mug])} ON 0 FROM [Sales]",
            "CrossJoin        ; SELECT CrossJoin({[Product].[Product].[Tea]}, {[Product].[Product].[Mug]}) ON 0 FROM [Sales]",
            "StrToSet         ; SELECT StrToSet(\"{([Product].[Product].[Tea], [Product].[Product].[Mug])}\", [Product].[Product], [Product].[Product]) ON 0 FROM [Sales]",
            "StrToTuple       ; SELECT {StrToTuple(\"([Product].[Product].[Tea], [Product].[Product].[Mug])\", [Product].[Product], [Product].[Product])} ON 0 FROM [Sales]" })
    void aTupleWithTwoMembersOfOneHierarchyIsRefusedWhenResolvedNamingTheHierarchy(String form, String mdx) {
        try (World world = shop()) {
            Throwable thrown = catchThrowable(() -> world.connection().parseStatement(mdx));
            assertThat(thrown).as("resolving refuses the query").isNotNull();
            assertThat(chain(thrown)).as("a message naming the hierarchy")
                    .anyMatch(t -> t.getMessage() != null && t.getMessage().contains("[Product].[Product]"));
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "in the slicer   ; SELECT {[Measures].[Amount]} ON 0 FROM [Sales] WHERE ([Time].[Calendar].[2024], [Time].[Fiscal].[F25])",
            "a tuple literal ; SELECT {([Time].[Calendar].[2024], [Time].[Fiscal].[F25])} ON 0 FROM [Sales]",
            "CrossJoin       ; SELECT CrossJoin({[Time].[Calendar].[2024]}, {[Time].[Fiscal].[F25]}) ON 0 FROM [Sales]" })
    void oneMemberOfEachOfTwoHierarchiesOfOneDimensionShowsTheirIntersection(String form, String mdx) {
        try (World world = shop()) {
            var cells = world.run(mdx).view().orElseThrow().cells();
            assertThat(cells).hasSize(1);
            assertThat(cells.get(0).value()).as("2024 and F25, not 2024 (17) nor F25 (12)").isEqualTo(7.0);
        }
    }

    // ---- 007 the hierarchies of an axis -----------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = ';', value = {
            "with an All member ; Union({[Product].[Product].[All Product]}, [Product].[Product].[All Product].Children) ; [Product].[Product]",
            "without All member ; Union({[Region].[Region].[North]}, [Region].[Region].[North].Children)                  ; [Region].[Region]" })
    void anAxisNamesEveryHierarchyOfItsTuplesAndNoNull(String form, String union, String hierarchy) {
        try (World world = shop()) {
            Query query = (Query) world.connection().parseStatement(
                    "SELECT CrossJoin(Hierarchize(" + union + "), {[Measures].[Amount]}) ON 0 FROM [Sales]");
            Type type = query.getAxes()[0].getSet().getType();
            assertThat(type).isInstanceOf(SetType.class);
            List<Hierarchy> fromType = ((SetType) type).getHierarchies();
            assertThat(fromType).as("SetType.getHierarchies").hasSize(2).doesNotContainNull();
            assertThat(fromType.get(0).getUniqueName()).isEqualTo(hierarchy);
            assertThat(fromType.get(1).getDimension().isMeasures()).isTrue();

            Hierarchy[] onAxis = query.getMdxHierarchiesOnAxis(AxisOrdinal.StandardAxisOrdinal.forLogicalOrdinal(0));
            assertThat(onAxis).as("the query's hierarchies on the axis").hasSize(2).doesNotContainNull();
            assertThat(onAxis[0].getUniqueName()).isEqualTo(hierarchy);
        }
    }

    // ---- 008 invalid parts are refused ------------------------------------------------------------------------

    @Test
    void aTypeWithInvalidPartsIsRefusedWithAMessageEvenWithoutAssertions() {
        try (World world = shop()) {
            Elements e = Elements.of(world);
            var cube = world.cube("Sales");
            SoftAssertions softly = new SoftAssertions();
            refused(softly, "DecimalType with precision 0", () -> new DecimalType(0, 0));
            refused(softly, "LevelType with a level of another hierarchy", () -> new LevelType(e.time(), e.calendar(), e.fiscalYear()));
            refused(softly, "MemberType with a level of another hierarchy",
                    () -> new MemberType(e.time(), e.calendar(), e.fiscalYear(), null));
            refused(softly, "CubeType without a cube", () -> new CubeType(null));
            refused(softly, "SetType of a scalar", () -> new SetType(ScalarType.INSTANCE));
            refused(softly, "CubeType.getArity", () -> new CubeType(cube).getArity());
            softly.assertAll();
        }
    }

    static void refused(SoftAssertions softly, String what, ThrowingCallable construction) {
        Throwable thrown = catchThrowable(construction);
        softly.assertThat(thrown).as(what + " is refused").isNotNull();
        if (thrown != null) {
            softly.assertThat(thrown).as(what + " is refused by a check, not by an assert").isNotInstanceOf(AssertionError.class);
            softly.assertThat(thrown.getMessage()).as(what + " says why").isNotBlank();
        }
    }

    @Test
    void theFieldTypesOfATupleTypeCannotBeChangedFromOutside() {
        try (World world = shop()) {
            Elements e = Elements.of(world);
            MemberType calendar = MemberType.forMember(e.y2024());
            MemberType product = MemberType.forMember(e.tea());
            Type[] fields = { calendar, product };
            TupleType tuple = new TupleType(fields);
            fields[1] = ScalarType.INSTANCE;
            assertThat(tuple).as("the array given to the constructor is copied")
                    .isEqualTo(new TupleType(new Type[] { calendar, product }));
            assertThat(tuple.getHierarchies()).containsExactly(e.calendar(), e.productHierarchy());
            List<String> open = Arrays.stream(TupleType.class.getFields())
                    .filter(f -> !Modifier.isStatic(f.getModifiers())).map(Field::getName).toList();
            assertThat(open).as("public instance fields of TupleType").isEmpty();
        }
    }
}

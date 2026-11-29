package accent.compiler;

import accent.source.SourceFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CollectionTypeNullabilityTest {
    @TempDir Path temp;

    @Test void enforcesEachCollectionAndElementContract() {
        for (String type : List.of("List<String>", "List<String?>", "List?<String>", "List?<String?>")) {
            boolean nullableCollection = type.startsWith("List?");
            boolean nullableElement = type.contains("String?");
            var nullAssignment = check("class Sample { void run() { " + type + " names = null } }");
            assertEquals(nullableCollection, nullAssignment.successful(), () -> type + ": " + nullAssignment.diagnostics());
            var nullInsertion = check("class Sample { void run(" + type + " names) { names"
                    + (nullableCollection ? "?" : "") + ".add(null) } }");
            assertEquals(nullableElement, nullInsertion.successful(), () -> type + ": " + nullInsertion.diagnostics());
        }
    }

    @Test void enforcesEachMapKeyAndValueContract() {
        for (String type : List.of("Map?<String, String?>", "Map<String, String?>",
                "Map?<String, String>", "Map<String, String>",
                "Map?<String?, String?>", "Map<String?, String?>",
                "Map?<String?, String>", "Map<String?, String>")) {
            boolean nullableMap = type.startsWith("Map?");
            boolean nullableKey = type.contains("<String?");
            boolean nullableValue = type.contains(", String?");
            var nullAssignment = check("class Sample { void run() { " + type + " values = null } }");
            assertEquals(nullableMap, nullAssignment.successful(), () -> type + ": " + nullAssignment.diagnostics());
            String receiver = "values" + (nullableMap ? "?" : "");
            for (String method : List.of("put", "putIfAbsent", "replace")) {
                var nullValue = check("class Sample { void run(" + type + " values) { "
                        + receiver + "." + method + "(\"key\", null)? } }");
                assertEquals(nullableValue, nullValue.successful(), () -> type + ": " + nullValue.diagnostics());
                var nullKey = check("class Sample { void run(" + type + " values) { "
                        + receiver + "." + method + "(null, \"value\")? } }");
                assertEquals(nullableKey, nullKey.successful(), () -> type + ": " + nullKey.diagnostics());
            }
        }
    }

    @Test void nullableKeysStillRequireTheDeclaredKeyType() {
        var result = check("class Sample { void run(Map<String?, String> values) { values.put(42, \"value\")? } }");
        assertFalse(result.successful());
        assertTrue(result.diagnostics().stream().anyMatch(d -> d.message().contains(
                "Map key must match the declared key type and nullability.")), () -> result.diagnostics().toString());
    }

    @Test void rejectsNullableMarkersAfterTypeArguments() {
        for (String declaration : List.of(
                "Map<String, String?>? values = null",
                "Map<String, String>? values = null",
                "List<String?>? names = null",
                "List<String>? names = null",
                "List?<String?>? names = null",
                "List<List<String?>?> names",
                "List<String?>? names()",
                "void run(List<String?>? names) {}")) {
            var result = check("class Sample { " + declaration + " }");
            assertFalse(result.successful(), declaration);
            assertTrue(result.diagnostics().stream().anyMatch(d -> d.message().contains(
                    "Place the nullable type marker before type arguments")), () -> result.diagnostics().toString());
        }
    }

    @Test void acceptsQualifiedNestedAndWildcardNullableTypes() {
        var result = check("""
                interface Sample {
                    java.util.List?<String?> names()
                    List?<List?<String?>> nested(List?<List?<String?>> values)
                    List?<? extends String> bounded(List?<?> values)
                    java.util.Map?<String, String?> values()
                    Map?<String, List?<String?>> grouped(Map?<String, String> input)
                }
                """);
        assertTrue(result.successful(), () -> result.diagnostics().toString());
    }

    private CompilationResult check(String source) {
        return new AccentCompiler().check(List.of(new SourceFile(Path.of("Sample.accent"), source)));
    }

    @Test void compilesAndRunsTypeMarkersAcrossFieldsParametersReturnsAndLocals() throws Exception {
        Path source = temp.resolve("Sample.accent");
        Files.writeString(source, """
                import java.util.List
                import java.util.Map
                import java.util.ArrayList
                class Sample {
                    List<String?> names = new ArrayList<>()
                    List?<String?> optional = null
                    List<String?> getNames() { return this.names }
                    List?<String?> getOptional() { return this.optional? }
                    static String first(List<String?> names)? { return names.get(0)? }
                    static String run() {
                        Map<String?, String> nullableKeys = new java.util.HashMap<>()
                        nullableKeys.put(null, "first")?
                        nullableKeys.putIfAbsent(null, "ignored")?
                        if (nullableKeys.get(null)? != "first") { throw new IllegalStateException() }
                        nullableKeys.replace(null, "second")?
                        if (not nullableKeys.replace(null, "second", "third")) { throw new IllegalStateException() }
                        if (not nullableKeys.containsKey(null)) { throw new IllegalStateException() }
                        if (nullableKeys.remove(null)? != "third") { throw new IllegalStateException() }
                        if (nullableKeys.containsKey(null)) { throw new IllegalStateException() }
                        Map<String?, String?> nullableKeysAndValues = new java.util.HashMap<>()
                        nullableKeysAndValues.put(null, null)?
                        if (not nullableKeysAndValues.containsKey(null)) { throw new IllegalStateException() }
                        Map<String, String?> values = new java.util.HashMap<>()
                        values.put("missing", null)?
                        values.put("name", "Alice")?
                        Map?<String, String?> optionalValues = null
                        optionalValues?.put("missing", null)?
                        Map<String, String> requiredValues = new java.util.HashMap<>()
                        requiredValues.put("name", "Bob")?
                        Map?<String, String> optionalRequiredValues = null
                        optionalRequiredValues?.put("name", "Bob")?
                        if (values.get("missing")? != null) { throw new IllegalStateException() }
                        if (requiredValues.get("absent")? != null) { throw new IllegalStateException() }
                        Sample sample = new Sample()
                        List<String?> names = sample.getNames()
                        names.add(null)
                        names.add("Alice")
                        List?<String?> optional = sample.getOptional()?
                        optional?.add(null)
                        List?<String> requiredElements = null
                        requiredElements?.add("Bob")
                        String first? = static.first(names)?
                        return first? else (names.get(1)? else "missing")
                    }
                }
                """);
        Path classes = temp.resolve("classes");
        var result = new AccentCompiler().compile(List.of(source), classes,
                List.of(System.getProperty("accent.test.runtimeClasspath")), temp.resolve("generated"), true);
        assertTrue(result.successful(), () -> result.diagnostics().toString());
        try (var loader = new URLClassLoader(new java.net.URL[]{classes.toUri().toURL()})) {
            assertEquals("Alice", loader.loadClass("Sample").getMethod("run").invoke(null));
        }
    }
}

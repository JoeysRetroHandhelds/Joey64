package com.joeysretro.joey64

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kotlin members that native code finds by name (GetMethodID, GetStaticMethodID, GetFieldID, GetStaticFieldID) have no
 * caller R8 can see: without a keep line in proguard-rules.pro a release build loses them while a debug build works.
 */
class NativeKeepRulesTest {
    private data class Lookup(val where: String, val name: String?, val signature: String?)
    /** One member line of a keep block: its class, its name and its parameters ("int,int"; null for a field). */
    private data class Kept(val owner: String, val name: String, val params: String?, val result: String)

    /** Lookups on Android's or Java's own classes ("name signature"), which R8 never touches. */
    private val systemMembers = emptySet<String>()

    private val lookupCall = Regex("""\bGet(?:Static)?(?:Method|Field)ID\s*\(""")

    private fun withoutComments(s: String) = s.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)) { m -> "\n".repeat(m.value.count { it == '\n' }) }
        .replace(Regex("""(?m)(^|\s)//.*$"""), "$1")

    /** The call's arguments up to its closing bracket, string literals left whole. */
    private fun arguments(s: String, from: Int): String {
        var depth = 1; var i = from; var quoted = false
        while (i < s.length && depth > 0) {
            when {
                quoted -> if (s[i] == '\\') i++ else if (s[i] == '"') quoted = false
                s[i] == '"' -> quoted = true
                s[i] == '(' -> depth++
                s[i] == ')' -> depth--
            }
            i++
        }
        return s.substring(from, (i - 1).coerceAtLeast(from))
    }

    private fun lookups(file: String, source: String): List<Lookup> {
        val s = withoutComments(source)
        return lookupCall.findAll(s).map { m ->
            val literals = Regex(""""([^"]*)"""").findAll(arguments(s, m.range.last + 1)).map { it.groupValues[1] }.toList()
            Lookup("$file:${s.substring(0, m.range.first).count { it == '\n' } + 1}", literals.getOrNull(0), literals.getOrNull(1))
        }.toList()
    }

    /** "(ILjava/lang/String;[B)V" -> ("int,java.lang.String,byte[]", "void"); a field's type has null parameters. */
    private fun javaTypes(signature: String): Pair<String?, String> {
        var i = 0
        fun next(): String {
            var arrays = 0
            while (signature[i] == '[') { arrays++; i++ }
            val t = when (signature[i++]) {
                'V' -> "void"; 'Z' -> "boolean"; 'B' -> "byte"; 'C' -> "char"; 'S' -> "short"; 'I' -> "int"; 'J' -> "long"; 'F' -> "float"; 'D' -> "double"
                else -> signature.substring(i, signature.indexOf(';', i)).also { i = signature.indexOf(';', i) + 1 }.replace('/', '.')
            }
            return t + "[]".repeat(arrays)
        }
        if (signature[0] != '(') return null to next()
        i = 1
        val params = ArrayList<String>()
        while (signature[i] != ')') params += next()
        i++
        return params.joinToString(",") to next()
    }

    /** Members of -keep and -keepclassmembers blocks. -keepnames and allowshrinking blocks let R8 remove the member. */
    private fun kept(rules: String): List<Kept> {
        val text = rules.lines().joinToString("\n") { it.substringBefore('#') }
        return Regex("""-(keep|keepclassmembers)((?:\s*,\s*\w+)*)\s+([^{}]*?)\{([^}]*)\}""").findAll(text)
            .filter { "allowshrinking" !in it.groupValues[2] }
            .flatMap { block ->
                val owner = block.groupValues[3].trim().substringAfterLast(' ')
                block.groupValues[4].split(';').map { it.trim() }.mapNotNull { line ->
                    Regex("""([\w.$\[\]]+)\s+([\w$]+)\s*(?:\(([^)]*)\))?$""").find(line)?.let { m ->
                        val isMethod = line.endsWith(")")
                        Kept(owner, m.groupValues[2], if (isMethod) m.groupValues[3].replace(" ", "") else null, m.groupValues[1])
                    }
                }
            }.toList()
    }

    private fun problem(l: Lookup, kept: List<Kept>): String? {
        if (l.name == null || l.signature == null) return "${l.where}: name and signature must be string literals, so this test can check them"
        if ("${l.name} ${l.signature}" in systemMembers) return null
        val (params, result) = javaTypes(l.signature)
        if (kept.any { it.name == l.name && it.params == params && it.result == result }) return null
        return "${l.where}: ${l.name}${l.signature} has no keep line in proguard-rules.pro ($result ${l.name}${params?.let { "($it)" } ?: ""};)"
    }

    private val cpp = File("src/main/cpp")
    private val sources get() = cpp.walkTopDown().filter { it.isFile && it.extension in setOf("c", "cc", "cpp", "cxx", "h", "hh", "hpp", "inl") }
    private val rules get() = File("proguard-rules.pro").readText()

    @Test fun everyMemberNativeCodeLooksUpIsKept() {
        val found = sources.flatMap { lookups(it.relativeTo(cpp).invariantSeparatorsPath, it.readText()) }.toList()
        assertTrue("no lookups found: is ${cpp.absolutePath} the native code?", found.size >= 5)
        val kept = kept(rules)
        assertEquals("", found.mapNotNull { problem(it, kept) }.joinToString("\n"))
    }

    /** A class of ours found by its path needs a -keep rule of its own. */
    @Test fun everyClassNativeCodeFindsIsKept() {
        val asked = sources.flatMap { f -> Regex("""FindClass\s*\(\s*"(com/joeysretro/[^"]+)"""").findAll(withoutComments(f.readText())).map { it.groupValues[1].replace('/', '.') } }.toList()
        val text = rules.lines().joinToString("\n") { it.substringBefore('#') }
        assertEquals(emptyList<String>(), asked.filterNot { Regex("""-keep\s+[^{}]*\b${Regex.escape(it)}(?![\w.$])""").containsMatchIn(text) })
    }

    /** A keep line for a renamed function keeps nothing, and R8 doesn't say so. */
    @Test fun keptMembersExistInKotlin() {
        val gone = kept(rules).filter { it.owner.startsWith("com.joeysretro.") && '*' !in it.owner }.filterNot { k ->
            val file = File("src/main/java/" + k.owner.substringBefore('$').replace('.', '/') + ".kt")
            file.isFile && Regex("""\b(fun|val|var)\s+${Regex.escape(k.name)}\b""").containsMatchIn(file.readText())
        }
        assertEquals(emptyList<Kept>(), gone)
    }

    @Test fun aMissingLineIsReported() {
        val l = lookups("x.cpp", "// GetMethodID(a, \"no\", \"()V\")\nauto f = env->GetStaticMethodID(\n  cls(b), \"earned\", \"(II)V\");\nenv->GetMethodID(c, name, sig);")
        assertEquals(listOf(Lookup("x.cpp:2", "earned", "(II)V"), Lookup("x.cpp:4", null, null)), l)
        fun ok(rule: String) = problem(l[0], kept(rule)) == null
        assertTrue(ok("-keepclassmembers class a.B {\n  public static void earned(int, int);\n}"))
        assertTrue(!ok("-keepclassmembers class a.B {\n  public static void earned(int);\n}"))
        assertTrue(!ok("-keepclassmembers class a.B {\n  # public static void earned(int, int);\n}"))
        assertTrue(!ok("-keepnames class a.B {\n  public static void earned(int, int);\n}"))
        assertTrue(!ok("-keepclassmembers,allowshrinking class a.B {\n  public static void earned(int, int);\n}"))
        assertTrue(problem(l[1], emptyList()) != null)
        assertEquals("int,java.lang.String,byte[]" to "boolean", javaTypes("(ILjava/lang/String;[B)Z"))
    }
}

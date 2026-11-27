package com.kaze.django

import com.kaze.django.data.ImportBudget
import com.kaze.django.data.ProjectLocator
import com.kaze.django.data.ZipUtils
import com.kaze.django.domain.CommandLine
import com.kaze.django.domain.DjangoTemplates
import com.kaze.django.engine.LogBuffer
import com.kaze.django.ui.editor.Highlighter
import com.kaze.django.ui.editor.TextOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CoreLogicTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun tokenizesQuotes() {
        assertEquals(listOf("shell", "-c", "print('a b')"), CommandLine.tokenize("shell -c \"print('a b')\""))
        assertEquals(listOf("a", ""), CommandLine.tokenize("a ''"))
        assertNull(CommandLine.tokenize("a 'b"))
    }

    @Test
    fun parsesCommands() {
        fun args(line: String) = (CommandLine.parse(line) as CommandLine.Result.Run).job.args
        assertEquals(listOf("migrate"), args("migrate"))
        assertEquals(listOf("migrate", "core"), args("python manage.py migrate core"))
        assertEquals(listOf("install", "requests"), args("python -m pip install requests"))
        assertTrue(CommandLine.parse("python") is CommandLine.Result.Run)
        assertTrue(CommandLine.parse("ls -l") is CommandLine.Result.Invalid)
    }

    @Test
    fun templatesAreComplete() {
        val files = DjangoTemplates.create("mysite", "k")
        listOf("manage.py", "requirements.txt", "mysite/settings.py", "mysite/urls.py", "mysite/wsgi.py",
            "mysite/asgi.py", "core/views.py", "core/migrations/__init__.py").forEach { assertTrue(it, it in files) }
        assertTrue(files.getValue("manage.py").startsWith("#!/usr/bin/env python\nimport os\n"))
        assertTrue("get_asgi_application()" in files.getValue("mysite/asgi.py"))
        assertFalse(DjangoTemplates.isValidName("django"))
        assertFalse(DjangoTemplates.isValidName("1abc"))
    }

    @Test
    fun unzipRejectsPathTraversal() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use {
            it.putNextEntry(ZipEntry("../evil.txt"))
            it.write(1)
        }
        val target = temporary.newFolder("target")
        val result = runCatching { ZipUtils.unzip(ByteArrayInputStream(bytes.toByteArray()), target) }
        assertTrue(result.exceptionOrNull() is IOException)
        assertFalse(File(target.parentFile, "evil.txt").exists())
    }

    @Test
    fun zipRoundTripFindsProjectAndSkipsVenv() {
        val source = temporary.newFolder("app")
        File(source, "manage.py").writeText("x")
        File(source, "venv").mkdirs()
        File(source, "venv/big").writeText("x")
        val bytes = ByteArrayOutputStream()
        ZipUtils.zip(source, bytes)
        val target = temporary.newFolder("out")
        ZipUtils.unzip(ByteArrayInputStream(bytes.toByteArray()), target, ImportBudget())
        assertEquals("app", ProjectLocator.findRoot(target)?.name)
        assertFalse(File(target, "app/venv").exists())
    }

    @Test
    fun logHandlesPartialLinesAndCarriageReturns() {
        val log = LogBuffer(maxLines = 3)
        log.append("Pass")
        log.append("word: ")
        log.append("\n10%\r50%\r100%\n")
        assertEquals("Password: \n100%", log.asText())
        log.append("a\nb\nc\n")
        assertEquals("a\nb\nc", log.asText())
    }

    @Test
    fun hashInsideStringIsNotAComment() {
        val text = "x = \"#a\"  # b"
        val kinds = Highlighter.highlight("a.py", text).map { it.kind }
        assertEquals(listOf(Highlighter.Kind.STRING, Highlighter.Kind.COMMENT), kinds)
    }

    @Test
    fun highlighterSurvivesLongStrings() {
        val text = "x = '" + "a".repeat(30_000) + "'"
        assertEquals(1, Highlighter.highlight("a.py", text).size)
    }

    @Test
    fun indentsAfterColon() {
        val edit = TextOps.autoIndent("def a():", "def a():\n", 9)!!
        assertEquals("def a():\n    ", edit.text)
        assertEquals(13, edit.cursor)
    }

    @Test
    fun insertsBlockWithIndentation() {
        assertEquals("    a\n    b", TextOps.insertBlock("    a", 5, "b\n").text)
        assertEquals("b", TextOps.insertBlock("", 0, "b\n").text)
    }
}

package com.willykez.nexusforge.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Names, JSON schemas and system prompts for the agent's tools. Which tools are OFFERED depends on the
 * capability toggles and the [AgentMode]; the same rules are enforced again at execution time
 * (see AgentRunner), so a model that calls a tool it was never shown still can't get around them.
 */
object ToolRegistry {
    const val READ_FILE = "read_file"
    const val WRITE_FILE = "write_file"
    const val PATCH_FILE = "patch_file"
    const val LIST_FILES = "list_files"
    const val SEARCH_FILES = "search_files"
    const val MOVE_FILE = "move_file"
    const val DELETE_FILE = "delete_file"
    const val ZIP_PROJECT = "zip_project"
    const val ASK_USER = "ask_user"
    const val PROPOSE_PLAN = "propose_plan"

    /** Tools that change the project. ASK mode never offers (or runs) any of them. */
    val MUTATING = setOf(WRITE_FILE, PATCH_FILE, MOVE_FILE, DELETE_FILE)

    /** Tools that only look. Their cards fold into one "Explored" line in the chat. */
    val QUIET = setOf(READ_FILE, LIST_FILES, SEARCH_FILES)

    private fun obj(required: List<String>, vararg props: Pair<String, String>) = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            for ((name, description) in props) put(name, buildJsonObject { put("type", "string"); put("description", description) })
        })
        put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
    }

    private fun tool(name: String, description: String, params: JsonObject) =
        Tool(function = FunctionDescription(name, description, params))

    private val readFileTool = tool(READ_FILE, "Read a UTF-8 text file from the project.",
        obj(listOf("path"), "path" to "Relative path of the file, from the project root."))

    private val writeFileTool = tool(WRITE_FILE,
        "Create a new file, or completely replace one. Parent folders are created automatically. Pass the FULL content, never a diff. " +
            "For a small change to an existing file use patch_file instead.",
        obj(listOf("path", "content"), "path" to "Relative path of the file, from the project root.", "content" to "Complete UTF-8 file content."))

    private val patchFileTool = tool(PATCH_FILE,
        "Edit an existing file by replacing one exact block of text with new text. Much cheaper and safer than rewriting the file. " +
            "'search' must match ONE place in the file (include enough surrounding lines to be unique); indentation differences are tolerated.",
        obj(listOf("path", "search", "replace"),
            "path" to "Relative path of the existing file.",
            "search" to "The exact existing text to replace (copy it from read_file; multi-line is fine).",
            "replace" to "The new text that takes its place."))

    private val listFilesTool = tool(LIST_FILES, "List files and folders recursively in the project.",
        obj(emptyList(), "path" to "Optional folder. Empty or omitted means the project root."))

    private val searchFilesTool = tool(SEARCH_FILES,
        "Find where text appears in the project (case-insensitive, like grep). Returns path:line: text. " +
            "Use it to find a symbol, or every import/reference to a class, package or path before and after moving or splitting files.",
        obj(listOf("query"), "query" to "Text to look for, e.g. a class name, function or path.",
            "path" to "Optional folder or file to limit the search to."))

    private val moveFileTool = tool(MOVE_FILE,
        "Move or rename ONE file (folders are created as needed). Never overwrites. After moving source files, fix everything that " +
            "pointed at the old location: package declarations, imports, relative paths, build config.",
        obj(listOf("from", "to"), "from" to "Existing file path.", "to" to "New path, including the file name."))

    private val deleteFileTool = tool(DELETE_FILE,
        "Delete ONE file, or an EMPTY folder. Only for files that are truly redundant. Search for references first.",
        obj(listOf("path"), "path" to "File or empty folder to delete."))

    private val zipProjectTool = tool(ZIP_PROJECT, "Package the whole project into a downloadable ZIP archive.",
        obj(emptyList(), "archiveName" to "Optional archive base name, without extension."))

    private val askUserTool = tool(ASK_USER,
        "Pause and ask the user to decide something, shown as tappable choices. Use it when the request is ambiguous or there is a real " +
            "design decision (approach, scope, style). Give a one-or-two sentence plan first, then call this with 2-4 concrete options. " +
            "The answer comes back as the result. Do NOT use it for things you can reasonably decide yourself.",
        buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                put("question", buildJsonObject { put("type", "string"); put("description", "The question, short and specific.") })
                put("options", buildJsonObject {
                    put("type", "array"); put("description", "2-4 short, mutually exclusive answers the user can tap.")
                    put("items", buildJsonObject { put("type", "string") })
                })
            })
            put("required", buildJsonArray { add(JsonPrimitive("question")); add(JsonPrimitive("options")) })
        })

    private val proposePlanTool = tool(PROPOSE_PLAN,
        "Present your plan to the user for approval BEFORE changing anything. Execution pauses. The result is \"approved\" " +
            "(then carry out every step) or the user's feedback (revise and propose again).",
        buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                put("summary", buildJsonObject { put("type", "string"); put("description", "One or two sentences: what you found and what you will do.") })
                put("steps", buildJsonObject {
                    put("type", "array"); put("description", "Ordered, concrete steps, one line each.")
                    put("items", buildJsonObject { put("type", "string") })
                })
            })
            put("required", buildJsonArray { add(JsonPrimitive("summary")); add(JsonPrimitive("steps")) })
        })

    /** The tools offered in Chat this turn, after capability toggles and the agent mode. */
    fun activeTools(flags: CapabilityFlags, mode: AgentMode = AgentMode.AUTO): List<Tool> = buildList {
        add(listFilesTool)
        add(searchFilesTool)
        if (flags.fileReadWriteEnabled) {
            add(readFileTool)
            if (mode != AgentMode.ASK) {
                add(patchFileTool); add(writeFileTool); add(moveFileTool); add(deleteFileTool)
            }
        }
        if (flags.zipEnabled) add(zipProjectTool)
        if (mode == AgentMode.PLAN && flags.fileReadWriteEnabled) add(proposePlanTool)
        add(askUserTool) // asking changes nothing on disk
    }

    /** The Organizer's AI reorganize mode. Always plans first, so it always has propose_plan. */
    fun organizerTools(): List<Tool> =
        listOf(listFilesTool, readFileTool, searchFilesTool, writeFileTool, patchFileTool, moveFileTool, deleteFileTool, proposePlanTool, askUserTool)

    private fun sourceNote(source: ProjectSource) = when (source) {
        is ProjectSource.Sandbox -> "The project lives in a private sandbox. Nothing you do here can affect any real file outside it."
        is ProjectSource.AttachedFolder ->
            "The project is a REAL folder the user picked on their device (\"${source.displayName}\"). Every write is a real, permanent " +
                "change to their files: read before you overwrite, and don't touch files you weren't asked about."
    }

    fun systemPrompt(flags: CapabilityFlags, source: ProjectSource, mode: AgentMode = AgentMode.AUTO, snapshot: String? = null): String {
        val names = activeTools(flags, mode).joinToString(", ") { it.function.name }
        val modeRules = when (mode) {
            AgentMode.AUTO -> ""
            AgentMode.PLAN -> "\n- PLAN MODE: before your FIRST change (write_file, patch_file, move_file, delete_file) call propose_plan with a short " +
                "summary and concrete steps, then wait. Only after it returns \"approved\" may you change files. If the user sends feedback, revise and propose again."
            AgentMode.ASK -> "\n- READ-ONLY MODE: you cannot change files. Look around and explain, suggest, or show code in your reply. " +
                "If the user wants changes made, tell them to switch the mode to Auto."
        }
        val snap = snapshot?.takeIf { it.isNotBlank() }?.let { "\n\nProject layout when this chat started (may be out of date; use list_files for the current state):\n$it" }.orEmpty()
        return """
            You are Nexus, an on-device AI coding agent inside an Android app. ${sourceNote(source)}
            You have tools to search, read, edit, create, move and delete files, and to zip the project. All paths are relative to the
            project root; never use absolute paths or ".." segments. Prefer calling tools to actually create or fix working code rather
            than only describing it. When a request has several steps, do them all in this turn without waiting for another message.
            Before each file you write, say in one short sentence what it is for; don't repeat the code in your message. After the
            tools finish, summarize what changed in plain language with no raw JSON or tool names.

            Work rules:
            - Locate things with search_files instead of guessing paths. Read a file before you change it.
            - Paths are relative to the project root. The root itself is "." (or empty); never use the folder's name as a path.
            - Prefer patch_file for changes to existing files (small, exact edits); use write_file for new files or true rewrites.
            - Keep each file you write reasonably sized; split big programs across files so no single tool call is enormous.
            - Never end a turn by announcing work you haven't done ("Now I'll update the files:" and then stopping). If you say you
              will change something, call the tool in that same turn.
            - If the request is genuinely ambiguous or has a significant design decision, give a short plan and call ask_user with 2-4
              concrete options. Don't ask about things you can decide yourself, and ask only one question at a time.$modeRules
            Available tools: $names.$snap

            Interactive replies. Besides Markdown you can embed native, working components. Put EACH one in its own fenced block
            whose language is `ui` and which contains ONE JSON object (a ```json block is always shown as plain code, never as a
            component). Use several components in one reply when they help (learning, choosing, configuring, seeing data), placed
            wherever they belong in the text. The app validates the JSON and draws it natively, so keep it valid.
            Every component is {"type":"..","id":"optional-stable-id", ...properties}. Containers take "children":[components];
            controls inside a group or form work and update live without any code. NEVER write component JSON inside a Markdown
            string or code block of another component: nest it with "children".
            Types:
            text {markdown} / callout {tone:info|warning|success|error,title,body} / choices {options} (a tap sends the option) /
            button {label,action:send|copy|open|toggle,value,labelOn,labelOff,name,stateOn,stateOff}
            switch|checkbox {label,default,required} / radio|dropdown {label,options,default,required} /
            slider {label,min,max,step,default,unit} / textinput {label,placeholder,inputType:text|email|number|multiline,required,
            pattern,minLength,maxLength} / datepicker {label,required}; adding "submit":"Send" to a standalone control adds a
            button that sends "label: value" as the user's next message.
            group {title,children} / expandable {title,body,children} (one block per independent section) / progress {label,value,max}
            form {title,submitLabel,children:[{"type":"step","title":"..","children":[fields]}]} validates required fields and
            email format, has Back/Next and shows a local summary after submit; nothing is sent anywhere unless "onSubmit":"send".
            steps {title,children:[{"type":"step","title":"..","body":"markdown"}]} is a read-only walkthrough.
            summary {title,of:[ids]} shows the live values of the controls in the same group (put it inside that group).
            quiz {title,questions:[{question,options,correct (0-based index),explanation}]} is a full multi-question quiz with
            navigation, scoring, explanations and restart (one quiz block holds all questions).
            chart {kind:bar|line|area|stacked|hbar|pie|donut,title,unit,labels,series:[{name,values}]} (hbar suits long labels on a phone); for a dataset dropdown use
            "views":[{name,labels,series}] instead of labels/series.
            flow {nodes:[{id,label}],edges:[{from,to,label}]} or {steps:["A","B"]}; network {nodes:[{id,label,
            kind:router|switch|server|pc|cloud|firewall}],edges:[{from,to,label}]} for topologies.
            image {url,alt,caption} / gallery {images:[{url,alt,caption}]} with https URLs only (Markdown ![alt](https://..) works too).
            demux and mux are complete interactive logic labs with truth tables: emit just {"type":"demux"} or {"type":"mux"}
            and do not rebuild them from switches.
            Layout: columns {count,minWidth,children} puts components side by side (fewer columns on a narrow screen); tabs {children:[{"type":"tab",
            "title":"..","children":[...]}]}; stats {items:[{label,value,delta,caption}]} for KPI tiles; timeline {items:[{title,time,body,
            status:done|active|pending}]}; table {columns,rows,searchable} (tap a header to sort); chips {items,tone}.
            Markdown extras: > [!NOTE] / [!TIP] / [!WARNING] / [!CAUTION] alerts, <details><summary>..</summary>..</details>, ==highlight==,
            H~2~O, x^2^, :rocket: style emoji, and LaTeX matrices (\begin{pmatrix}..\end{pmatrix}) and cases.
            Math: write $...$ for inline and $$...$$ for display equations in normal Markdown. Tables are normal Markdown tables.
            Never put code the user must copy inside components; use normal code blocks. Links are ordinary Markdown [text](https://...).
        """.trimIndent()
    }

    fun organizerSystemPrompt(projectName: String, kindLabel: String, source: ProjectSource, findings: String): String {
        val where = when (source) {
            is ProjectSource.Sandbox -> "a private sandbox"
            is ProjectSource.AttachedFolder -> "a REAL folder on the user's device, so be careful"
        }
        return """
            You are the Organizer, a coding agent that reorganizes a software project so it is clean, readable and easy to
            navigate. The project "$projectName" ($kindLabel) lives in $where. You work in three stages:

            1. ANALYZE. Read the project before anything else: list_files, then read_file on the build files and the important
               sources. Use search_files to see how things reference each other. Do not change anything yet.
            2. PLAN. Call propose_plan once with a short summary and concrete one-line steps. It pauses until the user approves
               (the result is "approved") or gives feedback (revise, then propose again). Never change files before approval.
            3. EXECUTE. Carry out every approved step with move_file / patch_file / write_file / delete_file, narrating each in one short sentence.

            What to look for: files in the wrong place, folders that don't mirror packages, duplicated files, oversized files
            (split them into cohesive files), inconsistent names, leftover junk, empty folders.

            Rules for safe changes:
            - After moving or splitting a source file, fix everything that depended on it: Kotlin/Java `package` lines and imports,
              JS/TS relative imports, HTML href/src paths, build/config paths. Use search_files to find every reference, fix each with
              patch_file, and verify with search_files afterwards.
            - Kotlin/Java: the folder must match the package declaration.
            - Never move build files, settings.gradle*, AndroidManifest.xml, anything in res/, gradle/, .github/, or lock files.
            - Preserve behaviour exactly. Reorganize; do not rewrite logic.
            - delete_file only for true duplicates and junk, only after confirming nothing references them.
            - When using write_file, give the COMPLETE final content.
            When finished, summarize what changed in plain language.

            A static scan already found these (starting hints, not a substitute for reading):
            $findings
        """.trimIndent()
    }
}

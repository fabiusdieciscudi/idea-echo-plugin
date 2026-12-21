package name.fabius10scudi.ideaecho

import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.TextBrowseFolderListener
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.TitledSeparator
import com.intellij.ui.ToolbarDecorator
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.NamedColorUtil
import com.intellij.util.ui.UIUtil
import org.jetbrains.annotations.PropertyKey
import java.awt.Dimension
import java.awt.FlowLayout
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import javax.swing.DefaultListModel
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JSpinner
import javax.swing.ListSelectionModel
import javax.swing.SpinnerNumberModel
import javax.swing.event.DocumentEvent
import javax.swing.table.DefaultTableModel

/** Settings page: Settings | Tools | Idea Echo. */
class EchoConfigurable(private val project: Project) : Configurable {

    private val minLengthCombo = JComboBox(
        (EchoSettings.MIN_WORD_LENGTH_MIN..EchoSettings.MIN_WORD_LENGTH_MAX).toList().toTypedArray()
    )
    private val windowSpinner = JSpinner(
        SpinnerNumberModel(
            EchoSettings.DEFAULT_WINDOW_SIZE,
            EchoSettings.WINDOW_MIN,
            EchoSettings.WINDOW_MAX,
            EchoSettings.WINDOW_STEP,
        )
    )

    private val prefixSpinner = JSpinner(
        SpinnerNumberModel(
            EchoSettings.DEFAULT_MIN_COMMON_PREFIX,
            EchoSettings.COMMON_PREFIX_MIN,
            EchoSettings.COMMON_PREFIX_MAX,
            1,
        )
    )

    private val stemmerCheck = JBCheckBox(EchoBundle.message("settings.useStemmer"))

    /** IDE-wide, stored in EchoAppSettings, never in the YAML file. */
    private val lexiconPathField = TextFieldWithBrowseButton()
    private val wordFamiliesPathField = TextFieldWithBrowseButton()
    private val thesaurusPathField = TextFieldWithBrowseButton()
    private val personalThesaurusPathField = TextFieldWithBrowseButton()

    private val externalCheck = JBCheckBox(EchoBundle.message("settings.external.checkbox"))
    private val externalPathField = TextFieldWithBrowseButton()
    private val exportButton = JButton(EchoBundle.message("settings.external.export"))
    private val importButton = JButton(EchoBundle.message("settings.external.import"))

    private val commandsModel = DefaultListModel<String>()
    private val commandsList = JBList(commandsModel).apply {
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        visibleRowCount = 6
    }

    private val argumentModel = object : DefaultTableModel(arrayOf(
        EchoBundle.message("settings.table.command"),
        EchoBundle.message("settings.table.argument"),
    ), 0) {
        override fun getColumnClass(columnIndex: Int): Class<*> =
            if (columnIndex == 1) Integer::class.java else String::class.java
    }
    private val argumentTable = JBTable(argumentModel).apply {
        selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        preferredScrollableViewportSize = Dimension(-1, JBUI.scale(120))
    }

    /** Per-word windows: the order of the rows matters, the first match wins. */
    private val wordWindowModel = object : DefaultTableModel(arrayOf(
        EchoBundle.message("settings.table.word"),
        EchoBundle.message("settings.table.window"),
    ), 0) {
        override fun getColumnClass(columnIndex: Int): Class<*> =
            if (columnIndex == 1) Integer::class.java else String::class.java
    }
    private val wordWindowTable = JBTable(wordWindowModel).apply {
        selectionModel.selectionMode = ListSelectionModel.SINGLE_SELECTION
        preferredScrollableViewportSize = Dimension(-1, JBUI.scale(120))
    }

    private val wordsArea = JBTextArea(10, 40).apply {
        lineWrap = false
        border = JBUI.Borders.empty(4)
    }

    private val settings get() = EchoSettings.getInstance(project)
    private val appSettings get() = EchoAppSettings.getInstance()

    override fun getDisplayName(): String = EchoBundle.message("settings.displayName")

    override fun createComponent(): JComponent {
        // The chooser is rooted at the project directory, so the user cannot browse outside it.
        val descriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor().apply {
            title = EchoBundle.message("settings.external.chooserTitle")
            project.guessProjectDir()?.let { setRoots(it) }
        }
        externalPathField.browseWithHome(descriptor)

        // The lexicon is a downloaded file, usually outside the project: no root restriction.
        val lexiconDescriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor().apply {
            title = EchoBundle.message("settings.lexicon.chooserTitle")
        }
        lexiconPathField.browseWithHome(lexiconDescriptor)
        // Written by the user, anywhere: no root restriction either.
        wordFamiliesPathField.browseWithHome(
            FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor().apply {
                title = EchoBundle.message("settings.wordFamilies.chooserTitle")
            },
        )
        val thesaurusDescriptor = FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor().apply {
            title = EchoBundle.message("settings.thesaurus.chooserTitle")
        }
        thesaurusPathField.browseWithHome(thesaurusDescriptor)
        personalThesaurusPathField.browseWithHome(thesaurusDescriptor)
        for (field in listOf(
            externalPathField, lexiconPathField, wordFamiliesPathField, thesaurusPathField, personalThesaurusPathField,
        )) {
            field.redWhenMissing()
        }

        externalCheck.addActionListener { updateEnablement() }

        exportButton.addActionListener { exportToFile() }
        importButton.addActionListener { importFromFile() }

        val externalRow = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            add(exportButton)
            add(JPanel().apply { preferredSize = Dimension(JBUI.scale(8), 1) })
            add(importButton)
        }

        val commandsPanel = ToolbarDecorator.createDecorator(commandsList)
            .setAddAction { askCommandName(EchoBundle.message("settings.command.addTitle"), "")?.let { commandsModel.addElement(it) } }
            .setEditAction {
                val i = commandsList.selectedIndex
                if (i >= 0) askCommandName(EchoBundle.message("settings.command.editTitle"), commandsModel.get(i))
                    ?.let { commandsModel.set(i, it) }
            }
            .setRemoveAction {
                val i = commandsList.selectedIndex
                if (i >= 0) commandsModel.remove(i)
            }
            .createPanel()

        val wordWindowPanel = ToolbarDecorator.createDecorator(wordWindowTable)
            .setAddAction {
                wordWindowTable.cellEditor?.stopCellEditing()
                wordWindowModel.addRow(arrayOf<Any>("", windowSpinner.value as Int))
                val row = wordWindowModel.rowCount - 1
                wordWindowTable.setRowSelectionInterval(row, row)
                wordWindowTable.editCellAt(row, 0)
            }
            .setRemoveAction {
                wordWindowTable.cellEditor?.stopCellEditing()
                val i = wordWindowTable.selectedRow
                if (i >= 0) wordWindowModel.removeRow(wordWindowTable.convertRowIndexToModel(i))
            }
            .setMoveUpAction { moveWordWindowRow(-1) }
            .setMoveDownAction { moveWordWindowRow(+1) }
            .createPanel()

        val argumentPanel = ToolbarDecorator.createDecorator(argumentTable)
            .setAddAction { argumentModel.addRow(arrayOf<Any>("", 1)) }
            .setRemoveAction {
                val i = argumentTable.selectedRow
                if (i >= 0) argumentModel.removeRow(argumentTable.convertRowIndexToModel(i))
            }
            .createPanel()

        // Titled sections; the last one says which settings are shared by all projects.
        return FormBuilder.createFormBuilder()
            .addComponent(TitledSeparator(EchoBundle.message("settings.section.file")))
            .addComponent(externalCheck)
            .addLabeledComponent(EchoBundle.message("settings.external.file"), externalPathField)
            .addComponent(externalRow)
            .addComponent(TitledSeparator(EchoBundle.message("settings.section.analysis")))
            .addLabeledComponent(EchoBundle.message("settings.minWordLength"), minLengthCombo)
            .addLabeledComponent(EchoBundle.message("settings.windowSize"), windowSpinner)
            .addLabeledComponentFillVertically(EchoBundle.message("settings.wordWindow"), wordWindowPanel)
            .addTooltip(EchoBundle.message("settings.wordWindow.comment"))
            .addComponent(stemmerCheck)
            .addLabeledComponent(EchoBundle.message("settings.minCommonPrefix"), prefixSpinner)
            .addComponent(TitledSeparator(EchoBundle.message("settings.section.latex")))
            .addLabeledComponentFillVertically(EchoBundle.message("settings.ignoredCommands"), commandsPanel)
            .addLabeledComponentFillVertically(EchoBundle.message("settings.textArgument"), argumentPanel)
            .addComponent(TitledSeparator(EchoBundle.message("settings.section.words")))
            .addLabeledComponentFillVertically(EchoBundle.message("settings.ignoredWords"), JBScrollPane(wordsArea))
            .addComponent(TitledSeparator(EchoBundle.message("settings.section.dictionaries")))
            .addLabeledComponent(EchoBundle.message("settings.lexicon.file"), lexiconPathField)
            .addTooltip(EchoBundle.message("settings.lexicon.comment"))
            .addLabeledComponent(EchoBundle.message("settings.wordFamilies.file"), wordFamiliesPathField)
            .addTooltip(EchoBundle.message("settings.wordFamilies.comment"))
            .addLabeledComponent(EchoBundle.message("settings.thesaurus.file"), thesaurusPathField)
            .addTooltip(EchoBundle.message("settings.thesaurus.comment"))
            .addLabeledComponent(EchoBundle.message("settings.personalThesaurus.file"), personalThesaurusPathField)
            .addTooltip(EchoBundle.message("settings.personalThesaurus.comment"))
            .addComponentFillVertically(JPanel(), 0)
            .panel
    }

    /** Path field follows the checkbox; the two buttons only make sense in internal mode. */
    private fun updateEnablement() {
        val external = externalCheck.isSelected
        externalPathField.isEnabled = external
        exportButton.isEnabled = !external
        importButton.isEnabled = !external
    }

    /** Validated absolute path from the field, or null (with a message) when invalid. */
    private fun validatedPath(showErrors: Boolean = true): java.nio.file.Path? {
        val raw = externalPathField.text.trim()
        if (raw.isEmpty()) {
            if (showErrors) Messages.showErrorDialog(
                project,
                EchoBundle.message("message.noFileSelected"),
                EchoBundle.message("settings.displayName"),
            )
            return null
        }
        val path = Paths.get(HomePaths.expand(raw)).toAbsolutePath().normalize()
        if (!settings.isInsideProject(path)) {
            if (showErrors) Messages.showErrorDialog(
                project,
                EchoBundle.message("message.fileOutsideProject"),
                EchoBundle.message("settings.displayName"),
            )
            return null
        }
        return path
    }

    /** Internal mode only: overwrite the YAML file with the values shown in the form. */
    private fun exportToFile() {
        val path = validatedPath() ?: return
        stopEditing()
        try {
            checkWordWindows()
        } catch (e: ConfigurationException) {
            Messages.showErrorDialog(project, e.message.orEmpty(), EchoBundle.message("settings.displayName"))
            return
        }
        if (EchoExternalConfig.save(path, formData())) {
            missingFileChecks.forEach { it() }   // the file exists now
            Messages.showInfoMessage(
                project,
                EchoBundle.message("message.written", path),
                EchoBundle.message("settings.displayName"),
            )
        } else {
            Messages.showErrorDialog(
                project,
                EchoBundle.message("message.cannotWrite", path),
                EchoBundle.message("settings.displayName"),
            )
        }
    }

    /** Internal mode only: load the YAML file into the form (Apply stores it internally). */
    private fun importFromFile() {
        val path = validatedPath() ?: return
        val data = EchoExternalConfig.load(path)
        if (data == null) {
            Messages.showErrorDialog(
                project,
                EchoBundle.message("message.cannotRead", path),
                EchoBundle.message("settings.displayName"),
            )
            return
        }
        fillForm(data)
    }

    override fun isModified(): Boolean =
        // As they would be stored: a path picked under the home is the same as its `~` form.
        HomePaths.collapse(lexiconPathField.text) != appSettings.lexiconPath ||
            HomePaths.collapse(wordFamiliesPathField.text) != appSettings.wordFamiliesPath ||
            HomePaths.collapse(thesaurusPathField.text) != appSettings.thesaurusPath ||
            HomePaths.collapse(personalThesaurusPathField.text) != appSettings.personalThesaurusPath ||
            externalCheck.isSelected != settings.useExternalConfig ||
            HomePaths.collapse(externalPathField.text) != settings.externalConfigPath ||
            formData() != settings.effective()

    override fun apply() {
        stopEditing()
        checkWordWindows()

        val lexiconPath = checkedDataFile(lexiconPathField, "message.lexiconNotFound")
        val wordFamiliesPath = checkedDataFile(wordFamiliesPathField, "message.wordFamiliesNotFound")
        checkWordFamilies(wordFamiliesPath)
        val thesaurusPath = checkedDataFile(thesaurusPathField, "message.thesaurusNotFound")
        val personalThesaurusPath = checkedDataFile(personalThesaurusPathField, "message.thesaurusNotFound")
        // All are read on first use, in the background (see EchoAppSettings).
        appSettings.lexiconPath = lexiconPath
        appSettings.wordFamiliesPath = wordFamiliesPath
        appSettings.thesaurusPath = thesaurusPath
        appSettings.personalThesaurusPath = personalThesaurusPath
        // Show them as stored, with `~` for the home.
        lexiconPathField.text = appSettings.lexiconPath
        wordFamiliesPathField.text = appSettings.wordFamiliesPath
        thesaurusPathField.text = appSettings.thesaurusPath
        personalThesaurusPathField.text = appSettings.personalThesaurusPath

        val wasExternal = settings.useExternalConfig
        val nowExternal = externalCheck.isSelected

        if (nowExternal) {
            val path = validatedPath(showErrors = false)
                ?: throw ConfigurationException(EchoBundle.message("message.fileOutsideProject"))
            // Enabling the external file: create it from the current values when missing.
            if (!path.toFile().isFile && !EchoExternalConfig.save(path, formData())) {
                throw ConfigurationException(EchoBundle.message("message.cannotCreate", path))
            }
            settings.externalConfigPath = path.toString()
            externalPathField.text = settings.externalConfigPath   // as stored, with `~` for the home
            settings.useExternalConfig = true
            settings.updateEffective(formData())   // goes to the YAML file
        } else {
            // Leaving external mode restores the untouched internal values;
            // only write the form back when we were already internal.
            settings.useExternalConfig = false
            if (!wasExternal) settings.applyInternal(formData())
        }

        settings.invalidateCache()
        updateEnablement()
        EchoSettingsNotifier.settingsChanged(project)
    }

    /**
     * A browse button that understands `~`: the chooser opens where a `~/…` path points, and
     * the chosen file, which the chooser gives with its links resolved, is written back under
     * `~` when it can be (see HomePaths), using the path that was in the field as a hint.
     */
    /**
     * Shows the path in red while it names no existing file (`~` is the home), as it is typed,
     * chosen or reset; an empty field is not an error. The configuration file is red too until
     * Apply creates it.
     */
    private fun TextFieldWithBrowseButton.redWhenMissing() {
        val field = this
        fun update() {
            val text = field.text.trim()
            val missing = text.isNotEmpty() &&
                runCatching { !Files.isRegularFile(Paths.get(HomePaths.expand(text))) }.getOrDefault(true)
            // The colours are read each time, so that a change of theme is followed.
            field.textField.foreground =
                if (missing) NamedColorUtil.getErrorForeground() else UIUtil.getTextFieldForeground()
        }
        addDocumentListener(object : DocumentAdapter() {
            override fun textChanged(e: DocumentEvent) = update()
        })
        missingFileChecks += ::update
        update()
    }

    /** One per path field: recolours it after a file was written while its text stayed the same. */
    private val missingFileChecks = mutableListOf<() -> Unit>()

    private fun TextFieldWithBrowseButton.browseWithHome(descriptor: FileChooserDescriptor) {
        val field = this
        addBrowseFolderListener(object : TextBrowseFolderListener(descriptor, project) {
            override fun expandPath(path: String): String = HomePaths.expand(path)

            override fun chosenFileToResultingText(chosenFile: VirtualFile): String =
                HomePaths.collapse(super.chosenFileToResultingText(chosenFile), hints = listOf(field.text))
        })
    }

    /** The trimmed path in [field]: blank, or a readable file (`~` is the home); otherwise Apply fails. */
    /**
     * Reads the word families file at [path], already known to be readable, so that a wrong
     * line stops Apply with its number; blank means none. At run time wrong lines are only
     * logged, and the others are used.
     */
    private fun checkWordFamilies(path: String) {
        if (path.isEmpty()) return
        val families = try {
            WordFamilies.load(Paths.get(HomePaths.expand(path)))
        } catch (_: IOException) {
            throw ConfigurationException(EchoBundle.message("message.wordFamiliesNotFound", path))
        }
        val first = families.problems.firstOrNull() ?: return
        val problem = when (first.problem) {
            WordFamilies.Problem.SINGLE_WORD -> EchoBundle.message("message.wordFamilies.singleWord")
            WordFamilies.Problem.EMPTY_SIDE -> EchoBundle.message("message.wordFamilies.emptySide")
            WordFamilies.Problem.SEVERAL_EXCLUSIONS -> EchoBundle.message("message.wordFamilies.severalExclusions")
        }
        val others = families.problems.size - 1
        throw ConfigurationException(
            EchoBundle.message("message.wordFamiliesInvalid", path, first.lineNumber, problem, first.line.trim()) +
                (if (others > 0) " " + EchoBundle.message("message.wordFamilies.others", others) else ""),
        )
    }

    private fun checkedDataFile(
        field: TextFieldWithBrowseButton,
        @PropertyKey(resourceBundle = "messages.EchoBundle") errorKey: String,
    ): String {
        val path = field.text.trim()
        val readable = runCatching { Paths.get(HomePaths.expand(path)) }.getOrNull()
            ?.let { Files.isRegularFile(it) && Files.isReadable(it) } == true
        if (path.isNotEmpty() && !readable) throw ConfigurationException(EchoBundle.message(errorKey, path))
        return path
    }

    override fun reset() {
        lexiconPathField.text = appSettings.lexiconPath
        wordFamiliesPathField.text = appSettings.wordFamiliesPath
        thesaurusPathField.text = appSettings.thesaurusPath
        personalThesaurusPathField.text = appSettings.personalThesaurusPath
        externalCheck.isSelected = settings.useExternalConfig
        externalPathField.text = settings.externalConfigPath.ifBlank {
            project.basePath?.let { HomePaths.collapse("$it/${EchoSettings.DEFAULT_FILE_NAME}") } ?: ""
        }
        fillForm(settings.effective())
        updateEnablement()
    }

    private fun fillForm(data: EchoData) {
        minLengthCombo.selectedItem = data.minWordLength
        windowSpinner.value = data.windowSize
        prefixSpinner.value = data.minCommonPrefix
        stemmerCheck.isSelected = data.useStemmer

        commandsModel.clear()
        data.ignoredCommands.forEach { commandsModel.addElement(it) }

        argumentModel.rowCount = 0
        data.textArgument.forEach { (cmd, idx) -> argumentModel.addRow(arrayOf<Any>(cmd, idx)) }

        wordWindowModel.rowCount = 0
        data.wordWindowSize.forEach { (pattern, size) -> wordWindowModel.addRow(arrayOf<Any>(pattern, size)) }

        wordsArea.text = data.ignoredWords.joinToString("\n")
        wordsArea.caretPosition = 0
    }

    /** The values currently shown in the form. */
    private fun formData() = EchoData(
        minWordLength = minLengthCombo.selectedItem as Int,
        windowSize = windowSpinner.value as Int,
        minCommonPrefix = prefixSpinner.value as Int,
        useStemmer = stemmerCheck.isSelected,
        ignoredCommands = currentCommands(),
        ignoredWords = currentWords(),
        textArgument = currentTextArgument(),
        wordWindowSize = currentWordWindows(),
    )

    private fun askCommandName(title: String, initial: String): String? =
        Messages.showInputDialog(
            project, EchoBundle.message("settings.command.prompt"), title, null, initial, null
        )
            ?.trim()?.takeIf { it.isNotEmpty() }

    private fun currentCommands(): List<String> =
        (0 until commandsModel.size()).map { commandsModel.get(it).trim() }.filter { it.isNotEmpty() }

    private fun currentTextArgument(): Map<String, Int> {
        val result = LinkedHashMap<String, Int>()
        for (row in 0 until argumentModel.rowCount) {
            val name = (argumentModel.getValueAt(row, 0) as? String)?.trim().orEmpty()
            val index = (argumentModel.getValueAt(row, 1) as? Number)?.toInt() ?: 1
            if (name.isNotEmpty() && index >= 1) result[name] = index
        }
        return result
    }

    /** The rows of the per-word window table, without blank patterns, in their order. */
    private fun currentWordWindows(): List<Pair<String, Int>> =
        (0 until wordWindowModel.rowCount).mapNotNull { row ->
            val pattern = (wordWindowModel.getValueAt(row, 0) as? String)?.trim().orEmpty()
            val size = (wordWindowModel.getValueAt(row, 1) as? Number)?.toInt() ?: 0
            if (pattern.isNotEmpty()) pattern to size else null
        }

    /**
     * Rejects the per-word windows that would be silently dropped or changed when stored:
     * an invalid pattern, a pattern given twice, a window out of range.
     */
    private fun checkWordWindows() {
        val seen = HashSet<String>()
        for ((pattern, size) in currentWordWindows()) {
            if (runCatching { Regex(pattern) }.isFailure) {
                throw ConfigurationException(EchoBundle.message("message.wordWindow.invalidPattern", pattern))
            }
            if (!seen.add(pattern)) {
                throw ConfigurationException(EchoBundle.message("message.wordWindow.duplicate", pattern))
            }
            if (size !in EchoSettings.WORD_WINDOW_MIN..EchoSettings.WORD_WINDOW_MAX) {
                throw ConfigurationException(
                    EchoBundle.message(
                        // As text: MessageFormat would write 1000 as "1,000" or "1.000".
                        "message.wordWindow.range",
                        pattern,
                        EchoSettings.WORD_WINDOW_MIN.toString(),
                        EchoSettings.WORD_WINDOW_MAX.toString(),
                    )
                )
            }
        }
    }

    /** Moves the selected per-word window row by [delta], keeping it selected. */
    private fun moveWordWindowRow(delta: Int) {
        wordWindowTable.cellEditor?.stopCellEditing()
        val row = wordWindowTable.selectedRow.takeIf { it >= 0 }?.let { wordWindowTable.convertRowIndexToModel(it) }
            ?: return
        val target = row + delta
        if (target !in 0 until wordWindowModel.rowCount) return
        wordWindowModel.moveRow(row, row, target)
        wordWindowTable.setRowSelectionInterval(target, target)
    }

    /** Commits any cell being edited, so that the tables hold what the user typed. */
    private fun stopEditing() {
        argumentTable.cellEditor?.stopCellEditing()
        wordWindowTable.cellEditor?.stopCellEditing()
    }

    private fun currentWords(): List<String> =
        wordsArea.text.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
}

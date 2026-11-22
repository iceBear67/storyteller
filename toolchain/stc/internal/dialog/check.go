package dialog

import (
	"regexp"
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"
)

var flowKeywords = map[string]struct{}{
	"expect": {},
	"check":  {},
	"set":    {},
	"goto":   {},
	"del":    {},
	"return": {},
	"wait":   {},
	"add":    {},
	"sub":    {},
}

var scriptCommands = map[string]struct{}{
	"expect": {},
	"check":  {},
	"set":    {},
	"goto":   {},
	"get":    {},
	"del":    {},
	"add":    {},
	"sub":    {},
	"size":   {},
	"return": {},
	"wait":   {},
}

var stCommands = map[string]struct{}{
	"expect": {},
	"check":  {},
	"goto":   {},
	"return": {},
}

var stateCommands = map[string]struct{}{
	"set":  {},
	"get":  {},
	"del":  {},
	"add":  {},
	"sub":  {},
	"size": {},
}

var frameKeys = map[string]struct{}{
	"intervalTicks": {},
}

var stateInlineForbidden = map[string]struct{}{
	"set": {},
	"del": {},
	"add": {},
	"sub": {},
}

var reservedKeys = map[string]struct{}{
	"dialogStack":          {},
	"dialogScriptChecksum": {},
	"dialogSuspended":      {},
}

type commandContext int

const (
	contextCommandAction commandContext = iota
	contextClickCommand
	contextInlineCommand
)

var (
	setIntegerPattern = regexp.MustCompile(`^[+-]?[0-9]+$`)
	setDecimalPattern = regexp.MustCompile(`^[+-]?(?:(?:[0-9]+\.[0-9]*|\.[0-9]+)(?:[eE][+-]?[0-9]+)?|[0-9]+[eE][+-]?[0-9]+)$`)
)

func classifySetValue(text string) StateKeyType {
	trimmed := strings.TrimSpace(text)
	if len(trimmed) >= 2 {
		first := trimmed[0]
		last := trimmed[len(trimmed)-1]
		if (first == '"' && last == '"') || (first == '\'' && last == '\'') {
			trimmed = trimmed[1 : len(trimmed)-1]
		}
	}
	switch {
	case trimmed == "true" || trimmed == "false":
		return StateKeyBoolean
	case setIntegerPattern.MatchString(trimmed):
		return StateKeyInteger
	case setDecimalPattern.MatchString(trimmed):
		return StateKeyDecimal
	default:
		return StateKeyString
	}
}

func (s *Script) checkScript() {
	if s.HasScriptID {
		s.DialogNames[s.ScriptID] = -1
	}
	for i := range s.Lines {
		line := &s.Lines[i]
		if line.Kind != KindDivider || line.Divider == nil {
			continue
		}
		divider := line.Divider
		if divider.Name.IsEmpty() || !validDialogName(divider.NameText) {
			continue
		}
		if _, exists := s.DialogNames[divider.NameText]; exists {
			s.addDiagnostic(i, divider.Name, SeverityError, "Duplicate dialog name: "+divider.NameText)
			continue
		}
		s.DialogNames[divider.NameText] = i
	}

	for i := range s.Lines {
		line := &s.Lines[i]
		if line.Command != nil {
			s.checkCommands(i, line.Command.Commands, contextCommandAction)
		}
		if line.Dialogue != nil {
			if line.Dialogue.Click != nil {
				s.checkCommands(i, line.Dialogue.Click.Commands, contextClickCommand)
			}
			for _, segment := range line.Dialogue.Text {
				if segment.Kind == SegmentInlineCommand {
					s.checkCommands(i, segment.Commands, contextInlineCommand)
				}
			}
		}
	}
}

func (s *Script) checkCommands(line int, commands []Command, context commandContext) {
	if len(commands) == 0 {
		return
	}
	raw := s.Lines[line].Text
	start := 0
	if spanText(raw, commands[0].Span) == "repeatable" {
		switch context {
		case contextCommandAction:
			s.addDiagnostic(line, commands[0].Span, SeverityError,
				"repeatable can only be used in a click command")
		case contextClickCommand:
			if len(commands) == 1 {
				s.addDiagnostic(line, commands[0].Span, SeverityError,
					"repeatable must be followed by a command")
				return
			}
			start = 1
		}
	}
	remaining := commands[start:]
	for index, command := range remaining {
		s.checkCommand(line, command, context)
		if context == contextInlineCommand || commandFlowWord(raw, command) != "return" {
			continue
		}
		if index+1 < len(remaining) {
			s.addDiagnostic(line, Span{Start: remaining[index+1].Span.Start, End: remaining[len(remaining)-1].Span.End},
				SeverityError, "Unreachable command after return")
		}
		break
	}
}

func commandFlowWord(raw string, command Command) string {
	words := wordSpans(raw, command.Span)
	if len(words) == 0 {
		return ""
	}
	first := spanText(raw, words[0])
	if first == "st" && len(words) > 1 {
		return spanText(raw, words[1])
	}
	return first
}

func (s *Script) checkCommand(line int, command Command, context commandContext) {
	raw := s.Lines[line].Text
	keyword := spanText(raw, command.FirstWord)
	if keyword == "try" {
		s.checkTryCommand(line, command, context, 1)
		return
	}
	if keyword == "state" {
		s.checkStateCommand(line, command, context)
		return
	}
	if keyword == "st" {
		s.checkStCommand(line, command, context)
		return
	}
	if _, ok := scriptCommands[keyword]; !ok {
		return
	}
	if context == contextInlineCommand && keyword != "get" && keyword != "size" {
		return
	}
	s.checkFlowCommand(line, command, keyword, 1)
}

func (s *Script) checkStCommand(line int, command Command, context commandContext) {
	raw := s.Lines[line].Text
	words := wordSpans(raw, command.Span)
	if len(words) < 2 {
		return
	}
	subcommand := spanText(raw, words[1])
	if subcommand == "try" {
		s.checkTryCommand(line, command, context, 2)
		return
	}
	if context == contextInlineCommand {
		return
	}
	if _, ok := stCommands[subcommand]; !ok {
		return
	}
	s.checkFlowCommand(line, command, subcommand, 2)
}

func (s *Script) checkTryCommand(line int, command Command, context commandContext, start int) {
	raw := s.Lines[line].Text
	words := wordSpans(raw, command.Span)
	if len(words) <= start {
		s.addDiagnostic(line, command.Span, SeverityError, "try requires a command")
		return
	}
	inner := Command{
		Span:      Span{Start: words[start].Start, End: command.Span.End},
		FirstWord: words[start],
	}
	s.checkCommand(line, inner, context)
}

func (s *Script) checkStateCommand(line int, command Command, context commandContext) {
	raw := s.Lines[line].Text
	words := wordSpans(raw, command.Span)
	if len(words) < 2 {
		s.addDiagnostic(line, command.Span, SeverityError, "state requires a subcommand")
		return
	}
	subcommand := spanText(raw, words[1])
	if _, ok := stateCommands[subcommand]; !ok {
		s.addDiagnostic(line, words[1], SeverityError, "Unknown state command: "+subcommand)
		return
	}
	if context == contextInlineCommand {
		if _, forbidden := stateInlineForbidden[subcommand]; forbidden {
			return
		}
	}
	s.checkFlowCommand(line, command, subcommand, 2)
}

func (s *Script) checkFlowCommand(line int, command Command, keyword string, start int) {
	raw := s.Lines[line].Text
	words := wordSpans(raw, command.Span)
	switch keyword {
	case "expect":
		for _, word := range words[start:] {
			s.checkDialogRef(line, word)
		}
	case "goto":
		if len(words) <= start {
			s.addDiagnostic(line, command.Span, SeverityError,
				"goto requires a dialog reference")
			return
		}
		if len(words) > start+1 {
			s.addDiagnostic(line, Span{Start: words[start+1].Start, End: words[len(words)-1].End}, SeverityError,
				"goto accepts exactly one dialog reference")
			return
		}
		s.checkDialogRef(line, words[start])
	case "set", "add", "sub":
		index := start
		if keyword == "set" && index < len(words) && spanText(raw, words[index]) == "frame" {
			index++
			if index >= len(words) {
				s.addDiagnostic(line, command.Span, SeverityError, "set requires a key")
				return
			}
			keySpan := words[index]
			keyName := spanText(raw, keySpan)
			if _, ok := frameKeys[keyName]; !ok {
				s.addDiagnostic(line, keySpan, SeverityError, "Unknown frame key: "+keyName)
				return
			}
			valueSpan := trimSpan(raw, Span{Start: keySpan.End, End: command.Span.End})
			if valueSpan.IsEmpty() {
				s.addDiagnostic(line, command.Span, SeverityError, "set requires a value")
				return
			}
			value := spanText(raw, valueSpan)
			if len(value) >= 2 {
				first := value[0]
				last := value[len(value)-1]
				if (first == '"' && last == '"') || (first == '\'' && last == '\'') {
					value = value[1 : len(value)-1]
				}
			}
			ticks, err := strconv.ParseInt(value, 10, 64)
			if err != nil {
				s.addDiagnostic(line, valueSpan, SeverityError, "Frame intervalTicks requires an integer value")
				return
			}
			if ticks < 0 {
				s.addDiagnostic(line, valueSpan, SeverityError, "Dialog interval cannot be negative")
			}
			return
		}
		global := false
		if index < len(words) && spanText(raw, words[index]) == "global" {
			global = true
			index++
		}
		if index >= len(words) {
			s.addDiagnostic(line, command.Span, SeverityError, keyword+" requires a key")
			return
		}
		keySpan := words[index]
		s.checkKey(line, keySpan)
		valueSpan := trimSpan(raw, Span{Start: keySpan.End, End: command.Span.End})
		if valueSpan.IsEmpty() {
			s.addDiagnostic(line, command.Span, SeverityError, keyword+" requires a value")
			return
		}
		keyName := spanText(raw, keySpan)
		if _, reserved := reservedKeys[keyName]; reserved {
			return
		}
		stateType := StateKeyUnknown
		if keyword == "set" {
			stateType = classifySetValue(spanText(raw, valueSpan))
		}
		s.StateKeys = append(s.StateKeys, StateKey{Name: keyName, Global: global, Type: stateType})
	case "get", "del", "size":
		index := start
		if keyword == "get" && index < len(words) && spanText(raw, words[index]) == "frame" {
			index++
			if index >= len(words) {
				s.addDiagnostic(line, command.Span, SeverityError, "get requires a key")
				return
			}
			keySpan := words[index]
			keyName := spanText(raw, keySpan)
			if _, ok := frameKeys[keyName]; !ok {
				s.addDiagnostic(line, keySpan, SeverityError, "Unknown frame key: "+keyName)
				return
			}
			if index+1 < len(words) {
				s.addDiagnostic(line, Span{Start: words[index+1].Start, End: words[len(words)-1].End}, SeverityError,
					"get accepts exactly one key")
			}
			return
		}
		global := false
		if index < len(words) && spanText(raw, words[index]) == "global" {
			global = true
			index++
		}
		if index >= len(words) {
			s.addDiagnostic(line, command.Span, SeverityError, keyword+" requires a key")
			return
		}
		keySpan := words[index]
		s.checkKey(line, keySpan)
		if index+1 < len(words) {
			s.addDiagnostic(line, Span{Start: words[index+1].Start, End: words[len(words)-1].End}, SeverityError,
				keyword+" accepts exactly one key")
			return
		}
		if keyword == "del" {
			keyName := spanText(raw, keySpan)
			if _, reserved := reservedKeys[keyName]; !reserved {
				s.StateKeys = append(s.StateKeys, StateKey{Name: keyName, Global: global, Type: StateKeyUnknown})
			}
		}
	case "check":
		if len(words) <= start {
			s.addDiagnostic(line, command.Span, SeverityError, "check requires an expression")
		}
	case "return":
		if len(words) > start+1 {
			s.addDiagnostic(line, Span{Start: words[start+1].Start, End: words[len(words)-1].End}, SeverityError,
				`return only accepts "all"`)
			return
		}
		if len(words) == start+1 {
			argument := spanText(raw, words[start])
			if argument != "all" {
				s.addDiagnostic(line, words[start], SeverityError, `return only accepts "all"`)
			}
		}
	}
}

func (s *Script) checkDialogRef(line int, span Span) {
	text := spanText(s.Lines[line].Text, span)
	s.DialogRefs = append(s.DialogRefs, DialogRef{Line: line, Span: span, Text: text})
	if !s.HasScriptID {
		return
	}
	scriptPart := ""
	dialogPart := text
	if separator := strings.IndexByte(text, ':'); separator >= 0 {
		scriptPart = text[:separator]
		dialogPart = text[separator+1:]
	}
	if dialogPart == "" {
		s.addDiagnostic(line, span, SeverityError, "Dialog reference has an empty dialog name: "+text)
		return
	}
	if scriptPart != "" && scriptPart != s.ScriptID {
		return
	}
	if _, exists := s.DialogNames[dialogPart]; !exists {
		s.addDiagnostic(line, span, SeverityError, "Unknown dialog: "+text)
	}
}

func (s *Script) checkKey(line int, span Span) {
	text := spanText(s.Lines[line].Text, span)
	for _, char := range text {
		if !isWordChar(char) {
			s.addDiagnostic(line, span, SeverityError, "Invalid key name: "+text)
			return
		}
	}
	if _, reserved := reservedKeys[text]; reserved {
		s.addDiagnostic(line, span, SeverityError, "Key is reserved: "+text)
	}
}

func isWordChar(char rune) bool {
	return char >= '0' && char <= '9' ||
		char >= 'A' && char <= 'Z' ||
		char >= 'a' && char <= 'z' ||
		char == '_' || char == '-' || char == '.' || char == '+'
}

func wordSpans(text string, span Span) []Span {
	var words []Span
	index := span.Start
	for index < span.End {
		for index < span.End {
			r, size := utf8.DecodeRuneInString(text[index:span.End])
			if !unicode.IsSpace(r) {
				break
			}
			index += size
		}
		if index >= span.End {
			break
		}
		start := index
		for index < span.End {
			r, size := utf8.DecodeRuneInString(text[index:span.End])
			if unicode.IsSpace(r) {
				break
			}
			index += size
		}
		words = append(words, Span{Start: start, End: index})
	}
	return words
}

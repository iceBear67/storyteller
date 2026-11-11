package dialog

import "strings"

type formatClass int

const (
	formatBlank formatClass = iota
	formatComment
	formatDivider
	formatDialogue
	formatCommand
	formatOther
)

func Format(text string) string {
	script := Analyze(text, "")
	lines := make([]string, 0, len(script.Lines))
	classes := make([]formatClass, 0, len(script.Lines))
	lastAction := formatOther
	for i := range script.Lines {
		value, class := formatLine(&script.Lines[i])
		if class == formatDivider {
			lines, classes = insertBlankBeforeTrailingComments(lines, classes)
			lastAction = formatOther
		} else if class == formatDialogue || class == formatCommand {
			if (lastAction == formatDialogue && class == formatCommand) ||
				(lastAction == formatCommand && class == formatDialogue) {
				lines, classes = insertBlankBeforeTrailingComments(lines, classes)
			}
			lastAction = class
		} else if class == formatOther {
			lastAction = formatOther
		}
		lines = append(lines, value)
		classes = append(classes, class)
	}
	formatted := strings.Join(lines, "\n")
	if formatted != "" && !strings.HasSuffix(formatted, "\n") {
		formatted += "\n"
	}
	return formatted
}

func formatLine(line *Line) (string, formatClass) {
	raw := line.Text
	switch line.Kind {
	case KindBlank:
		return "", formatBlank
	case KindComment:
		if line.Comment == nil || line.Comment.Start < 0 || line.Comment.End > len(raw) || line.Comment.Start >= line.Comment.End {
			return strings.TrimSpace(raw), formatComment
		}
		return formatCommentText(raw[line.Comment.Start:line.Comment.End]), formatComment
	case KindDivider:
		return formatDividerLine(raw), formatDivider
	}
	codeEnd := len(raw)
	comment := ""
	if line.Comment != nil && line.Comment.Start >= 0 && line.Comment.End <= len(raw) && line.Comment.Start <= line.Comment.End {
		codeEnd = line.Comment.Start
		comment = formatCommentText(raw[line.Comment.Start:line.Comment.End])
	}
	codeSpan := trimSpan(raw, Span{Start: 0, End: codeEnd})
	code := raw[codeSpan.Start:codeSpan.End]
	if line.Kind == KindCommand || line.Kind == KindDialogue {
		code = formatCode(raw, codeSpan, line)
	}
	if comment != "" {
		if code == "" {
			return comment, actionClass(line.Kind)
		}
		return code + " " + comment, actionClass(line.Kind)
	}
	return code, actionClass(line.Kind)
}

func formatCode(raw string, codeSpan Span, line *Line) string {
	if line.Condition != nil && line.Condition.Closed {
		conditionEnd := line.Condition.Close.End
		if conditionEnd < codeSpan.Start || conditionEnd > codeSpan.End {
			return raw[codeSpan.Start:codeSpan.End]
		}
		actionSpan := trimSpan(raw, Span{Start: conditionEnd, End: codeSpan.End})
		condition := raw[codeSpan.Start:conditionEnd]
		if actionSpan.IsEmpty() {
			return condition
		}
		return condition + " " + formatAction(raw, actionSpan, line)
	}
	if line.Condition != nil {
		return raw[codeSpan.Start:codeSpan.End]
	}
	return formatAction(raw, codeSpan, line)
}

func formatAction(raw string, span Span, line *Line) string {
	text := raw[span.Start:span.End]
	if line.Dialogue == nil || line.Dialogue.Colon == nil {
		return text
	}
	colon := line.Dialogue.Colon
	if colon.Start < span.Start || colon.End > span.End {
		return text
	}
	speaker := strings.TrimSpace(raw[span.Start:colon.Start])
	body := strings.TrimSpace(raw[colon.End:span.End])
	if body == "" {
		return speaker + ":"
	}
	return speaker + ": " + body
}

func formatDividerLine(raw string) string {
	trimmed := strings.TrimSpace(raw)
	if len(trimmed) <= 3 {
		return trimmed
	}
	name := strings.TrimSpace(trimmed[3:])
	if name == "" {
		return "---"
	}
	return "--- " + name
}

func formatCommentText(text string) string {
	if text == "" || text[0] != '#' {
		return strings.TrimSpace(text)
	}
	body := strings.TrimSpace(text[1:])
	if body == "" {
		return "#"
	}
	return "# " + body
}

func actionClass(kind LineKind) formatClass {
	switch kind {
	case KindDialogue:
		return formatDialogue
	case KindCommand:
		return formatCommand
	default:
		return formatOther
	}
}

func insertBlankBeforeTrailingComments(lines []string, classes []formatClass) ([]string, []formatClass) {
	if len(lines) == 0 || lines[len(lines)-1] == "" {
		return lines, classes
	}
	index := len(lines)
	for index > 0 && classes[index-1] == formatComment {
		index--
	}
	if index == 0 || lines[index-1] == "" {
		return lines, classes
	}
	lines = append(lines[:index], append([]string{""}, lines[index:]...)...)
	classes = append(classes[:index], append([]formatClass{formatBlank}, classes[index:]...)...)
	return lines, classes
}

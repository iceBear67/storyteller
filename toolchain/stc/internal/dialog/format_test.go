package dialog

import "testing"

func TestFormat(t *testing.T) {
	tests := []struct {
		input string
		want  string
	}{
		{"Alice:hello", "Alice: hello\n"},
		{"Alice :  hello", "Alice: hello\n"},
		{"Alice:", "Alice:\n"},
		{"Alice:   ", "Alice:\n"},
		{":hi", ": hi\n"},
		{":   ", ":\n"},
		{"(flag)Alice: hi", "(flag) Alice: hi\n"},
		{"(flag)   [say hi]", "(flag) [say hi]\n"},
		{"(flag)Alice:hi#note", "(flag) Alice: hi # note\n"},
		{"(flag)# note", "(flag) # note\n"},
		{"(a && (b))Alice: hi", "(a && (b)) Alice: hi\n"},
		{"( a )  Alice: hi", "( a ) Alice: hi\n"},
		{"#comment", "# comment\n"},
		{"##comment", "# #comment\n"},
		{"## foo", "# # foo\n"},
		{"#", "#\n"},
		{"#   ", "#\n"},
		{"  # comment", "# comment\n"},
		{"Alice: hi#comment", "Alice: hi # comment\n"},
		{"Alice:hi#comment", "Alice: hi # comment\n"},
		{"Alice:#note", "Alice: # note\n"},
		{"Alice:   # note", "Alice: # note\n"},
		{"[say hi]#note", "[say hi] # note\n"},
		{"Alice: hi #", "Alice: hi #\n"},
		{"---name", "--- name\n"},
		{"---   name", "--- name\n"},
		{"---", "---\n"},
		{"  --- name", "--- name\n"},
		{"--- name # x", "--- name # x\n"},
		{"Alice: hi\n[say hi]", "Alice: hi\n\n[say hi]\n"},
		{"[say hi]\nAlice: hi", "[say hi]\n\nAlice: hi\n"},
		{"Alice: hi\n[say hi]\nAlice: bye", "Alice: hi\n\n[say hi]\n\nAlice: bye\n"},
		{"Alice: hi\nBob: bye", "Alice: hi\nBob: bye\n"},
		{"[say a]\n[say b]", "[say a]\n[say b]\n"},
		{"Alice: hi\n--- next\nBob: bye", "Alice: hi\n\n--- next\nBob: bye\n"},
		{"# top\n--- next", "# top\n--- next\n"},
		{"Alice: hi\n# section\n--- next", "Alice: hi\n\n# section\n--- next\n"},
		{"Alice: hi\n--- a\n--- b", "Alice: hi\n\n--- a\n\n--- b\n"},
		{"Alice: hi\n(flag)Bob: bye", "Alice: hi\n(flag) Bob: bye\n"},
		{"Alice: hi\n(flag)[say hi]", "Alice: hi\n\n(flag) [say hi]\n"},
		{"Alice: hi\n\n[say hi]", "Alice: hi\n\n[say hi]\n"},
		{"Alice: hi\n# note\n[say hi]", "Alice: hi\n\n# note\n[say hi]\n"},
		{"Alice: hi\n\n# note\n[say hi]", "Alice: hi\n\n# note\n[say hi]\n"},
		{"#\n[say hi]", "#\n[say hi]\n"},
		{"Alice: hi\r\n[say hi]", "Alice: hi\n\n[say hi]\n"},
		{"   Alice: hi   ", "Alice: hi\n"},
		{"Alice: red&ctext&r $get key$ [say hi] @a", "Alice: red&ctext&r $get key$ [say hi] @a\n"},
		{"Alice: id \\#100", "Alice: id \\#100\n"},
		{"\\# not a comment", "\\# not a comment\n"},
		{"[say hi]@a", "[say hi]@a\n"},
		{"[say hi]  @a", "[say hi]  @a\n"},
		{"Alice: hi\n\n", "Alice: hi\n\n"},
		{"(unclosed Alice: hi", "(unclosed Alice: hi\n"},
		{"[say hi", "[say hi\n"},
		{"Alice: $unclosed", "Alice: $unclosed\n"},
		{"[]", "[]\n"},
		{"", ""},
		{"\n", "\n"},
		{"  ", ""},
		{"Alice: hi\n  ", "Alice: hi\n"},
	}
	for _, test := range tests {
		t.Run(test.input, func(t *testing.T) {
			if got := Format(test.input); got != test.want {
				t.Fatalf("Format(%q) = %q, want %q", test.input, got, test.want)
			}
			if twice := Format(test.want); twice != test.want {
				t.Fatalf("Format is not idempotent for %q: got %q", test.want, twice)
			}
		})
	}
}

func FuzzFormat(f *testing.F) {
	for _, seed := range []string{
		"",
		"Alice:hello",
		"(flag)Alice:hi#note",
		"--- name",
		"[say hi]\nAlice: hi",
		"(unclosed Alice: hi",
		"Alice: $unclosed",
		"#comment",
	} {
		f.Add(seed)
	}
	f.Fuzz(func(t *testing.T, input string) {
		formatted := Format(input)
		if again := Format(formatted); again != formatted {
			t.Fatalf("Format is not idempotent for %q: %q then %q", input, formatted, again)
		}
	})
}

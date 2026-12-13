# Diagnostic messages follow the style guide

Applies to:
```
*Messages*.kt
*Errors*.kt
*Diagnostics*.kt
!test
!tests
!testData
!testFixtures
```

Diagnostic messages follow the style guide in `docs/diagnostic_message_style_guide.md`.

Diagnostic messages are the messages registered for diagnostic factories in a `KtDiagnosticFactoryToRendererMap`
(e.g. `map.put(FACTORY, "Message.", ...)`), and the text built for such messages by other code in these files.
Other code matching the file patterns of this rule, e.g. declarations of diagnostic factories, is not subject to it.

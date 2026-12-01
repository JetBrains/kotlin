@file:Suppress("PackageDirectoryMismatch") // The generated files are located in another directory

package org.jetbrains.kotlin.kmp.lexer

import org.jetbrains.kotlin.kmp.KotlinSyntaxElementTypes
import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import com.intellij.platform.syntax.util.lexer.FlexLexer
import org.jetbrains.annotations.ApiStatus
import kotlin.jvm.JvmStatic // Not needed on JVM, but needed when compiling other targets

@ApiStatus.Experimental
%%

%{
  private class State(val state: Int, val lBraceCount: Int, val requiredInterpolationPrefix: Int) {
      override fun toString(): String {
          return "yystate = $state" +
                  (if (lBraceCount == 0) "" else "lBraceCount = $lBraceCount") +
                  (if (requiredInterpolationPrefix == -1) "" else "requiredInterpolationPrefix = $requiredInterpolationPrefix")
      }
  }

  private val states: MutableList<State> = mutableListOf()
  private var lBraceCount = 0
  private var requiredInterpolationPrefix = 0

  private var commentStart = 0
  private var commentDepth = 0

  private fun pushState(state: Int) {
      states.add(State(yystate(), lBraceCount, requiredInterpolationPrefix))
      lBraceCount = 0
      requiredInterpolationPrefix = -1
      yybegin(state)
  }

  private fun pushInterpolationPrefix(interpolationPrefix: Int) {
      states.add(State(yystate(), lBraceCount, requiredInterpolationPrefix))
      lBraceCount = 0
      requiredInterpolationPrefix = interpolationPrefix
      yybegin(STRING_PREFIX)
  }

  private fun popState() {
      val state: State = states.removeLast()
      lBraceCount = state.lBraceCount
      requiredInterpolationPrefix = state.requiredInterpolationPrefix
      yybegin(state.state)
  }

  private fun commentStateToTokenType(state: Int): SyntaxElementType {
    return when (state) {
      BLOCK_COMMENT -> KotlinSyntaxElementTypes.BLOCK_COMMENT
      DOC_COMMENT -> KotlinSyntaxElementTypes.DOC_COMMENT
      else -> throw IllegalArgumentException("Unexpected state: $state")
    }
  }
%}

%unicode
%class KotlinFlexLexer
%implements FlexLexer
%function advance
%type SyntaxElementType

%xstate STRING_PREFIX STRING RAW_STRING SHORT_TEMPLATE_ENTRY BLOCK_COMMENT DOC_COMMENT
%state LONG_TEMPLATE_ENTRY UNMATCHED_BACKTICK

DIGIT=[0-9]
DIGIT_OR_UNDERSCORE = [_0-9]
DIGITS = {DIGIT} {DIGIT_OR_UNDERSCORE}*
HEX_DIGIT=[0-9A-Fa-f]
HEX_DIGIT_OR_UNDERSCORE = [_0-9A-Fa-f]
WHITE_SPACE_CHAR=[\ \n\t\f]

// TODO: prohibit '$' in identifiers?
LETTER = [:letter:]|_
IDENTIFIER_PART=[:digit:]|{LETTER}
PLAIN_IDENTIFIER={LETTER} {IDENTIFIER_PART}*
// TODO: this one MUST allow everything accepted by the runtime
// TODO: Replace backticks with one backslash at the beginning
ESCAPED_IDENTIFIER = `[^`\n]+`
IDENTIFIER = {PLAIN_IDENTIFIER}|{ESCAPED_IDENTIFIER}
FIELD_IDENTIFIER = \${IDENTIFIER}

EOL_COMMENT="/""/"[^\n]*
SHEBANG_COMMENT="#!"[^\n]*

INTEGER_LITERAL = {DECIMAL_INTEGER_LITERAL} | {HEX_INTEGER_LITERAL} | {BIN_INTEGER_LITERAL}
DECIMAL_INTEGER_LITERAL = {DIGIT} {DIGIT_OR_UNDERSCORE}* {TYPED_INTEGER_SUFFIX}
HEX_INTEGER_LITERAL = 0 [Xx] {HEX_DIGIT_OR_UNDERSCORE}* {TYPED_INTEGER_SUFFIX}
BIN_INTEGER_LITERAL = 0 [Bb] {DIGIT_OR_UNDERSCORE}* {TYPED_INTEGER_SUFFIX}
TYPED_INTEGER_SUFFIX = [Uu]? [Ll]?

DOUBLE_LITERAL = {DIGITS}? "." {DIGITS} {EXPONENT_PART}? [Ff]?
               | {DIGITS} ({EXPONENT_PART} [Ff]? | [Ff])
EXPONENT_PART = [Ee][+-]? {DIGIT_OR_UNDERSCORE}*

CHARACTER_LITERAL="'"([^\\\'\n]|{ESCAPE_SEQUENCE})*("'"|\\)?
// TODO: introduce symbols (e.g. 'foo) as another way to write string literals
ESCAPE_SEQUENCE=\\(u{HEX_DIGIT}{HEX_DIGIT}{HEX_DIGIT}{HEX_DIGIT}|[^\n])

INTERPOLATION = \$+
// ANY_ESCAPE_SEQUENCE = \\[^]
THREE_QUO = (\"\"\")
THREE_OR_MORE_QUO = ({THREE_QUO}\"*)

REGULAR_STRING_PART=[^\\\"\n\$]+
SHORT_TEMPLATE_ENTRY={INTERPOLATION}{IDENTIFIER}
LONELY_DOLLAR=\$+
LONG_TEMPLATE_ENTRY_START={INTERPOLATION}\{
LONELY_BACKTICK=`

%%

// String templates

{INTERPOLATION}?\" {
            val interpolationPrefix = yylength() - 1
            pushInterpolationPrefix(maxOf(interpolationPrefix, 1))
            yypushback(1)
            if (interpolationPrefix != 0) return KotlinSyntaxElementTypes.INTERPOLATION_PREFIX
}

<STRING_PREFIX> {THREE_QUO}      {
            yybegin(RAW_STRING)
            return KotlinSyntaxElementTypes.OPEN_QUOTE
}
<RAW_STRING> \n                  { return KotlinSyntaxElementTypes.REGULAR_STRING_PART }
<RAW_STRING> \"                  { return KotlinSyntaxElementTypes.REGULAR_STRING_PART }
<RAW_STRING> \\                  { return KotlinSyntaxElementTypes.REGULAR_STRING_PART }
<RAW_STRING> {THREE_OR_MORE_QUO} {
            val length = yytext().length
            if (length <= 3) { // closing """
                popState()
                return KotlinSyntaxElementTypes.CLOSING_QUOTE
            } else { // some quotes at the end of a string, e.g. """ "foo""""
                yypushback(3) // return the closing quotes (""") to the stream
                return KotlinSyntaxElementTypes.REGULAR_STRING_PART
            }
}

<STRING_PREFIX> \"          {
            yybegin(STRING)
            return KotlinSyntaxElementTypes.OPEN_QUOTE
}
<STRING> \n                 {
            popState()
            yypushback(1)
            return KotlinSyntaxElementTypes.DANGLING_NEWLINE
}
<STRING> \"                 {
            popState()
            return KotlinSyntaxElementTypes.CLOSING_QUOTE
}
<STRING> {ESCAPE_SEQUENCE}  { return KotlinSyntaxElementTypes.ESCAPE_SEQUENCE }

<STRING, RAW_STRING> {REGULAR_STRING_PART}         { return KotlinSyntaxElementTypes.REGULAR_STRING_PART }
<STRING, RAW_STRING> {SHORT_TEMPLATE_ENTRY} {
            var interpolationPrefix = 0
            var i = 0
            while (i < yylength()) {
                if (yycharat(i) == '$') {
                    interpolationPrefix++
                } else {
                    break
                }
                i++
            }
            val rest = yylength() - interpolationPrefix
            if (interpolationPrefix == requiredInterpolationPrefix) {
                pushState(SHORT_TEMPLATE_ENTRY)
                yypushback(rest)
                return KotlinSyntaxElementTypes.SHORT_TEMPLATE_ENTRY_START
            } else if (interpolationPrefix < requiredInterpolationPrefix) {
                yypushback(rest)
                return KotlinSyntaxElementTypes.REGULAR_STRING_PART
            } else {
                yypushback(requiredInterpolationPrefix + rest)
                return KotlinSyntaxElementTypes.REGULAR_STRING_PART
            }
}
// Only *this* keyword is itself an expression valid in this position
// *null*, *true* and *false* are also keywords and expression, but it does not make sense to put them
// in a string template for it'd be easier to just type them in without a dollar
<SHORT_TEMPLATE_ENTRY> "this"          {
            popState()
            return KotlinSyntaxElementTypes.THIS_KEYWORD
}
<SHORT_TEMPLATE_ENTRY> {IDENTIFIER}    {
            popState()
            return KotlinSyntaxElementTypes.IDENTIFIER
}

<STRING, RAW_STRING> {LONELY_DOLLAR}               { return KotlinSyntaxElementTypes.REGULAR_STRING_PART }
<STRING, RAW_STRING> {LONG_TEMPLATE_ENTRY_START} {
            val interpolationPrefix = yylength() - 1
            if (interpolationPrefix == requiredInterpolationPrefix) {
                pushState(LONG_TEMPLATE_ENTRY)
                return KotlinSyntaxElementTypes.LONG_TEMPLATE_ENTRY_START
            } else if (interpolationPrefix < requiredInterpolationPrefix) {
                yypushback(1)
                return KotlinSyntaxElementTypes.REGULAR_STRING_PART
            } else {
                yypushback(requiredInterpolationPrefix + 1)
                return KotlinSyntaxElementTypes.REGULAR_STRING_PART
            }
}
<LONG_TEMPLATE_ENTRY> "{"              {
            lBraceCount++
            return KotlinSyntaxElementTypes.LBRACE
}
<LONG_TEMPLATE_ENTRY> "}"              {
            if (lBraceCount == 0) {
                popState()
                return KotlinSyntaxElementTypes.LONG_TEMPLATE_ENTRY_END
            }
            lBraceCount--
            return KotlinSyntaxElementTypes.RBRACE
}

// (Nested) comments

"/**/" {
    return KotlinSyntaxElementTypes.BLOCK_COMMENT
}

"/**" {
            pushState(DOC_COMMENT)
            commentDepth = 0
            commentStart = getTokenStart()
}

"/*" {
            pushState(BLOCK_COMMENT)
            commentDepth = 0
            commentStart = getTokenStart()
}

<BLOCK_COMMENT, DOC_COMMENT> {
    "/*" {
            commentDepth++
    }

    <<EOF>> {
            val state = yystate()
            popState()
            zzStartRead = commentStart
            return commentStateToTokenType(state)
    }

    "*/" {
            if (commentDepth > 0) {
                commentDepth--
            }
            else {
                 val state = yystate()
                 popState()
                 zzStartRead = commentStart
                 return commentStateToTokenType(state)
            }
    }

    [\s\S] {}
}

// Mere mortals

({WHITE_SPACE_CHAR})+ { return KotlinSyntaxElementTypes.WHITE_SPACE }

{EOL_COMMENT} { return KotlinSyntaxElementTypes.EOL_COMMENT }
{SHEBANG_COMMENT} {
            if (zzCurrentPos == 0) {
                return KotlinSyntaxElementTypes.SHEBANG_COMMENT
            }
            else {
                yypushback(yylength() - 1)
                return KotlinSyntaxElementTypes.HASH
            }
}

{INTEGER_LITERAL}\.\. {
            yypushback(2)
            return KotlinSyntaxElementTypes.INTEGER_LITERAL
}
{INTEGER_LITERAL} { return KotlinSyntaxElementTypes.INTEGER_LITERAL }

{DOUBLE_LITERAL}     { return KotlinSyntaxElementTypes.FLOAT_LITERAL }

{CHARACTER_LITERAL} { return KotlinSyntaxElementTypes.CHARACTER_LITERAL }

"typealias"  { return KotlinSyntaxElementTypes.TYPE_ALIAS_KEYWORD }
"interface"  { return KotlinSyntaxElementTypes.INTERFACE_KEYWORD }
"continue"   { return KotlinSyntaxElementTypes.CONTINUE_KEYWORD }
"package"    { return KotlinSyntaxElementTypes.PACKAGE_KEYWORD }
"return"     { return KotlinSyntaxElementTypes.RETURN_KEYWORD }
"object"     { return KotlinSyntaxElementTypes.OBJECT_KEYWORD }
"while"      { return KotlinSyntaxElementTypes.WHILE_KEYWORD }
"break"      { return KotlinSyntaxElementTypes.BREAK_KEYWORD }
"class"      { return KotlinSyntaxElementTypes.CLASS_KEYWORD }
"throw"      { return KotlinSyntaxElementTypes.THROW_KEYWORD }
"false"      { return KotlinSyntaxElementTypes.FALSE_KEYWORD }
"super"      { return KotlinSyntaxElementTypes.SUPER_KEYWORD }
"typeof"     { return KotlinSyntaxElementTypes.TYPEOF_KEYWORD }
"when"       { return KotlinSyntaxElementTypes.WHEN_KEYWORD }
"true"       { return KotlinSyntaxElementTypes.TRUE_KEYWORD }
"this"       { return KotlinSyntaxElementTypes.THIS_KEYWORD }
"null"       { return KotlinSyntaxElementTypes.NULL_KEYWORD }
"else"       { return KotlinSyntaxElementTypes.ELSE_KEYWORD }
"try"        { return KotlinSyntaxElementTypes.TRY_KEYWORD }
"val"        { return KotlinSyntaxElementTypes.VAL_KEYWORD }
"var"        { return KotlinSyntaxElementTypes.VAR_KEYWORD }
"fun"        { return KotlinSyntaxElementTypes.FUN_MODIFIER }
"for"        { return KotlinSyntaxElementTypes.FOR_KEYWORD }
"is"         { return KotlinSyntaxElementTypes.IS_KEYWORD }
"in"         { return KotlinSyntaxElementTypes.IN_MODIFIER }
"if"         { return KotlinSyntaxElementTypes.IF_KEYWORD }
"do"         { return KotlinSyntaxElementTypes.DO_KEYWORD }
"as"         { return KotlinSyntaxElementTypes.AS_KEYWORD }

{FIELD_IDENTIFIER} { return KotlinSyntaxElementTypes.FIELD_IDENTIFIER }
{IDENTIFIER} { return KotlinSyntaxElementTypes.IDENTIFIER }
\!in{IDENTIFIER_PART}        {
            yypushback(3)
            return KotlinSyntaxElementTypes.EXCL
}
\!is{IDENTIFIER_PART}        {
            yypushback(3)
            return KotlinSyntaxElementTypes.EXCL
}

"..."        { return KotlinSyntaxElementTypes.RESERVED }
"==="        { return KotlinSyntaxElementTypes.EQEQEQ }
"!=="        { return KotlinSyntaxElementTypes.EXCLEQEQEQ }
"!in"        { return KotlinSyntaxElementTypes.NOT_IN }
"!is"        { return KotlinSyntaxElementTypes.NOT_IS }
"as?"        { return KotlinSyntaxElementTypes.AS_SAFE }
"++"         { return KotlinSyntaxElementTypes.PLUSPLUS }
"--"         { return KotlinSyntaxElementTypes.MINUSMINUS }
"<="         { return KotlinSyntaxElementTypes.LTEQ }
">="         { return KotlinSyntaxElementTypes.GTEQ }
"=="         { return KotlinSyntaxElementTypes.EQEQ }
"!="         { return KotlinSyntaxElementTypes.EXCLEQ }
"&&"         { return KotlinSyntaxElementTypes.ANDAND }
"&"          { return KotlinSyntaxElementTypes.AND }
"||"         { return KotlinSyntaxElementTypes.OROR }
"|"          { return KotlinSyntaxElementTypes.OR }
"*="         { return KotlinSyntaxElementTypes.MULTEQ }
"/="         { return KotlinSyntaxElementTypes.DIVEQ }
"%="         { return KotlinSyntaxElementTypes.PERCEQ }
"+="         { return KotlinSyntaxElementTypes.PLUSEQ }
"-="         { return KotlinSyntaxElementTypes.MINUSEQ }
"->"         { return KotlinSyntaxElementTypes.ARROW }
"=>"         { return KotlinSyntaxElementTypes.DOUBLE_ARROW }
".."         { return KotlinSyntaxElementTypes.RANGE }
"..<"        { return KotlinSyntaxElementTypes.RANGE_UNTIL }
"::"         { return KotlinSyntaxElementTypes.COLONCOLON }
"["          { return KotlinSyntaxElementTypes.LBRACKET }
"]"          { return KotlinSyntaxElementTypes.RBRACKET }
"{"          { return KotlinSyntaxElementTypes.LBRACE }
"}"          { return KotlinSyntaxElementTypes.RBRACE }
"("          { return KotlinSyntaxElementTypes.LPAR }
")"          { return KotlinSyntaxElementTypes.RPAR }
"."          { return KotlinSyntaxElementTypes.DOT }
"*"          { return KotlinSyntaxElementTypes.MUL }
"+"          { return KotlinSyntaxElementTypes.PLUS }
"-"          { return KotlinSyntaxElementTypes.MINUS }
"!"          { return KotlinSyntaxElementTypes.EXCL }
"/"          { return KotlinSyntaxElementTypes.DIV }
"%"          { return KotlinSyntaxElementTypes.PERC }
"<"          { return KotlinSyntaxElementTypes.LT }
">"          { return KotlinSyntaxElementTypes.GT }
"?"          { return KotlinSyntaxElementTypes.QUEST }
":"          { return KotlinSyntaxElementTypes.COLON }
";;"         { return KotlinSyntaxElementTypes.DOUBLE_SEMICOLON}
";"          { return KotlinSyntaxElementTypes.SEMICOLON }
"="          { return KotlinSyntaxElementTypes.EQ }
","          { return KotlinSyntaxElementTypes.COMMA }
"#"          { return KotlinSyntaxElementTypes.HASH }
"@"          { return KotlinSyntaxElementTypes.AT }

{LONELY_BACKTICK} {
            pushState(UNMATCHED_BACKTICK)
            return SyntaxTokenTypes.BAD_CHARACTER
}

// error fallback
[\s\S]       { return SyntaxTokenTypes.BAD_CHARACTER }
// error fallback for exclusive states
<STRING, RAW_STRING, SHORT_TEMPLATE_ENTRY, BLOCK_COMMENT, DOC_COMMENT> .
             { return SyntaxTokenTypes.BAD_CHARACTER }


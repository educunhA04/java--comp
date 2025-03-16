grammar Javamm;

@header {
    package pt.up.fe.comp2025;
}

// LEXER RULES (no separate STRING token)
IMPORT         : 'import';
CLASS          : 'class';
EXTENDS        : 'extends';
PUBLIC         : 'public';
STATIC         : 'static';
VOID           : 'void';
RETURN         : 'return';
INT            : 'int';
BOOLEAN        : 'boolean';
TRUE           : 'true';
FALSE          : 'false';
THIS           : 'this';
NEW            : 'new';
IF             : 'if';
ELSE           : 'else';
WHILE          : 'while';
OPEN_CURLY     : '{';
CLOSE_CURLY    : '}';
OPEN_PAREN     : '(';
CLOSE_PAREN    : ')';
OPEN_BRACKET   : '[';
CLOSE_BRACKET  : ']';
STATEMENT_END  : ';';
SEPARATOR      : ',';
DOT_OPERATOR   : '.';
EQUALS_SIGN    : '=';
LOGICAL_AND    : '&&';
LESS_THAN      : '<';
ADD_OP         : '+';
SUBTRACT_OP    : '-';
MULTIPLY_OP    : '*';
DIVIDE_OP      : '/';
NEGATION_OP    : '!';
TRIPLE_DOTS    : '...';

ID
 : [a-zA-Z_$] [a-zA-Z_$0-9]*
 ;

INTLIT
 : '0' | [1-9][0-9]*
 ;

WS
 : [ \t\n\r\f]+ -> skip
 ;

COMMENT
 : '//' ~[\r\n]* -> skip
 ;

MULTI_LINE_COMMENT
 : '/*' .*? '*/' -> skip
 ;


/* Parser Rules */

program
  : importDecl* classDecl EOF
  ;

importDecl
  : IMPORT ID (DOT_OPERATOR ID)* STATEMENT_END
  ;

classDecl
  : CLASS name=ID (EXTENDS superClass=ID)? OPEN_CURLY varDecl* methodDecl* CLOSE_CURLY
  ;

varDecl
  : type ID STATEMENT_END
  ;


methodDecl
  : (PUBLIC)? (STATIC)? (type | VOID) ID
    OPEN_PAREN paramList? CLOSE_PAREN
    OPEN_CURLY varDecl* stmt* (RETURN expr STATEMENT_END)?
    CLOSE_CURLY
  ;

paramList
  : paramDecl (SEPARATOR paramDecl)*
  ;

paramDecl
  : type ID
  ;

/**
 * Allow arrays for any reference type:
 * The alternatives:
 *   - int[]
 *   - int...
 *   - boolean
 *   - int
 *   - ID []   (e.g. String[])
 *   - ID      (e.g. MyClass)
 */
type
  : INT OPEN_BRACKET CLOSE_BRACKET
  | INT TRIPLE_DOTS
  | BOOLEAN
  | INT
  | ID OPEN_BRACKET CLOSE_BRACKET
  | ID
  ;

stmt
  : OPEN_CURLY stmt* CLOSE_CURLY
  | IF OPEN_PAREN expr CLOSE_PAREN stmt ELSE stmt
  | WHILE OPEN_PAREN expr CLOSE_PAREN stmt
  | expr STATEMENT_END
  | ID EQUALS_SIGN expr STATEMENT_END
  | ID OPEN_BRACKET expr CLOSE_BRACKET EQUALS_SIGN expr STATEMENT_END
  ;

expr
  : logicalAndExpr
  ;

logicalAndExpr
  : relExpr (LOGICAL_AND relExpr)*
  ;

relExpr
  : addExpr (LESS_THAN addExpr)*
  ;

addExpr
  : mulExpr ((ADD_OP | SUBTRACT_OP) mulExpr)*
  ;

mulExpr
  : unaryExpr ((MULTIPLY_OP | DIVIDE_OP) unaryExpr)*
  ;

unaryExpr
  : NEGATION_OP unaryExpr
  | postFixExpr
  ;

postFixExpr
  : primary
    ( OPEN_BRACKET expr CLOSE_BRACKET
    | DOT_OPERATOR 'length'
    | DOT_OPERATOR ID OPEN_PAREN (expr (SEPARATOR expr)*)? CLOSE_PAREN
    )*
  ;

primary
  : OPEN_PAREN expr CLOSE_PAREN
  | OPEN_BRACKET (expr (SEPARATOR expr)*)? CLOSE_BRACKET
  | NEW INT OPEN_BRACKET expr CLOSE_BRACKET
  | NEW ID OPEN_PAREN CLOSE_PAREN
  | INTLIT
  | TRUE
  | FALSE
  | ID
  | THIS
  ;

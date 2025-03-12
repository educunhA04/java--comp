grammar Javamm;

@header {
    package pt.up.fe.comp2025;
}

/* ------------------ LEXER RULES ------------------ */
IMPORT         : 'import';
CLASS          : 'class';
EXTENDS        : 'extends';
PUBLIC         : 'public';
STATIC         : 'static';
VOID           : 'void';
MAIN           : 'main';
STRING         : 'String';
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

/* ------------------ PARSER RULES ------------------ */

program
  : importDecl* classDecl EOF
  ;

importDecl
  : IMPORT ID (DOT_OPERATOR ID)* STATEMENT_END
  ;

classDecl
  : CLASS ID (EXTENDS ID)? OPEN_CURLY varDecl* methodDecl* CLOSE_CURLY
  ;

varDecl
  : type ID STATEMENT_END
  ;

methodDecl
  : (PUBLIC)? (type | VOID) ID OPEN_PAREN (type ID (SEPARATOR type ID)*)? CLOSE_PAREN
      OPEN_CURLY varDecl* stmt* (RETURN expr STATEMENT_END)? CLOSE_CURLY
    | (PUBLIC)? STATIC VOID MAIN OPEN_PAREN STRING OPEN_BRACKET CLOSE_BRACKET ID CLOSE_PAREN
      OPEN_CURLY varDecl* stmt* CLOSE_CURLY
  ;

type
  : INT OPEN_BRACKET CLOSE_BRACKET
  | INT TRIPLE_DOTS
  | BOOLEAN
  | INT
  | STRING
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

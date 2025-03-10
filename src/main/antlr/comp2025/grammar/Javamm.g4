grammar Javamm;

@header {
    package pt.up.fe.comp2025;
}

CLASS : 'class' ;
IMPORT : 'import';
INT : 'int' ;
PUBLIC : 'public' ;
RETURN : 'return' ;
MAIN : 'main';
STATIC : 'static';

INTEGER : '0' | [1-9][0-9]* ;
ID : [a-zA-Z_$][a-zA-Z_$0-9]* ;

COMMENT : '//' ~[\r\n]* -> skip ;
MULTI_LINE_COMMENT : '/*' .*? '*/' -> skip ;


WS : [ \t\n\r\f]+ -> skip ;

program
    : (importDecl)* classDecl EOF
    ;

importDecl
    : IMPORT name=ID ('.' parent=ID)* ';'
    ;

classDecl
    : CLASS name=ID ( 'extends' parent=ID )? '{'
            (varDecl)* (methodDecl)*
          '}'
    ;

varDecl
    : type name=ID ';'
    ;

type
    : INT '[' ']'
    | INT '...'
    | 'boolean'
    | 'void'
    | ID
    ;

methodDecl locals[boolean isPublic=false]
    : (PUBLIC {$isPublic=true;})?
        type name=ID
        '(' (param (',' param)*)? ')'  // Corrigido para aceitar mais de um parâmetro
        '{' varDecl* stmt* '}'
    | PUBLIC STATIC 'void' MAIN '(' 'String' '[' ']' ID ')' '{'
        varDecl* stmt*
      '}'
    ;

param
    : type name=ID
    ;

stmt
    : expr '=' expr ';' #AssignStmt
    | RETURN expr ';' #ReturnStmt
    | 'if' '(' expr ')' stmt ('else' stmt)? #IfStmt
    | 'while' '(' expr ')' stmt #WhileStmt
    ;


expr
    : expr op= ('*'|'/') expr #BinaryExpr
    | expr op= ('+'|'-') expr #BinaryExpr
    | value=INTEGER #IntegerLiteral
    | name=ID #VarRefExpr
    | 'io' '.' 'println' '(' expr ')' #PrintlnStmt
    ;



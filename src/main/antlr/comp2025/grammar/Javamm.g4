grammar Javamm;

@header {
    package pt.up.fe.comp2025;
}

program
    : importDecl* classDecl+ EOF
    ;

importDecl
    : 'import' importPartList ';'
    ;

importPartList
    : importPart ('.' importPart)*
    ;

importPart
    : name=ID
    ;

classDecl
    : 'class' name=ID ('extends' superClass=ID)? '{' varDecl* methodDecl* '}'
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

methodDecl
    : 'public'? type name=ID '(' paramList? ')' '{' (varDecl | stmt)* returnDecl '}' #NormalMethodDecl
    | 'public'? 'static' 'void' name='main' '(' mainArg1=ID '[' ']' mainArg2=ID ')' '{' (varDecl | stmt)* '}' #MainMethodDecl
    ;


paramList
    : paramDecl (',' paramDecl)*
    ;

paramDecl
    : type name=ID                           #NormalParamDecl
    | type '...' name=ID                     #VarargsParamDecl
    ;


returnDecl
    : 'return' expr ';'                         #ReturnStmt
    ;

type
    : 'int' '[' ']'                             #IntArrayType
    | 'int'                                     #IntType
    | 'boolean'                                 #BooleanType
    | name=ID                                   #ClassType
    ;

stmt
    : '{' stmt* '}'                             #BlockStmt
    | 'if' '(' expr ')' stmt ('else' stmt)?     #IfStmt
    | 'while' '(' expr ')' stmt                 #WhileStmt
    | expr ';'                                  #ExprStmt
    | name=ID '=' expr ';'                      #AssignStmt
    | name=ID '[' expr ']' '=' expr ';'         #ArrayAssignStmt
    ;

argList
    : expr (',' expr)*
    ;

expr
    : expr op=('*' | '/') expr                  #BinaryExpr
    | expr op=('+' | '-') expr                  #BinaryExpr
    | expr op=('<' | '&&') expr                 #BinaryExpr
    | '!' expr                                  #UnaryExpr
    | '(' expr ')'                              #ParenExpr
    | 'new' name=ID '(' ')'                     #NewClassExpr
    | 'new' 'int' '[' expr ']'                  #NewArrayExpr
    | '[' (expr (',' expr)*)? ']'               #ArrayInitExpr
    | 'this'                                    #ThisExpr
    | 'true'                                    #TrueExpr
    | 'false'                                   #FalseExpr
    | value=INTEGER                             #IntegerLiteral
    | name=ID                                   #IdentifierExpr
    | expr '.' methodName=ID '(' argList? ')'   #MethodCallExpr
    | expr '.' 'length'                         #LengthExpr
    | expr '[' expr ']'                         #ArrayAccessExpr
    | name=ID '(' argList? ')'                  #LocalMethodCallExpr
    | 'new' name=ID '[' expr ']'                #NewObjectArrayExpr
    ;

INTEGER : [0-9]+ ;
ID      : [a-zA-Z_$][a-zA-Z_$0-9]* ;
WS      : [ \t\r\n]+ -> skip ;
LineComment : '//' ~[\r\n]* -> skip ;
Comment     : '/*' .*? '*/' -> skip ;

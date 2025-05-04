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
    : type name=ID ';'
    ;

methodDecl
    : 'public'? 'static'? type name=ID '(' paramList? ')' '{' varDecl* stmt* '}' #NormalMethodDecl
    ;

paramList
    : paramDecl (',' paramDecl)*
    ;

paramDecl
    : type name=ID                           #NormalParamDecl
    | type '...' name=ID                     #VarargsParamDecl
    ;


type
    : 'int' '[' ']'                         #IntArrayType
    | 'int' '...'                           #VarargType
    | name=ID '[' ']'                       #ObjectArrayType
    | 'int'                                 #IntType
    | 'boolean'                             #BooleanType
    | 'void'                                #VoidType
    | name=ID                               #ClassType
    ;

stmt
    : '{' stmt* '}'                         #BlockStmt
    | 'if' '(' expr ')' stmt ('else' (stmt | ))? #IfStmt
    | 'while' '(' expr ')' stmt             #WhileStmt
    | expr ';'                              #ExprStmt
    | name=ID '=' expr ';'                  #AssignStmt
    | name=ID '[' expr ']' '=' expr ';'     #ArrayAssignStmt
    | 'return' expr ';'                     #ReturnStmt
    ;

argList
    : expr (',' expr)*
    ;

expr
    : '(' expr ')'                           #ParenExpr
    | expr op=('*' | '/') expr               #BinaryExpr
    | expr op=('+' | '-') expr               #BinaryExpr
    | expr op=('<' | '&&') expr              #BinaryExpr
    | '!' expr                               #UnaryExpr
    | 'new' name=ID '(' ')'                  #NewClassExpr
    | 'new' 'int' '[' expr ']'               #NewArrayExpr
    | '[' (expr (',' expr)*)? ']'            #ArrayInitExpr
    | 'this'                                 #ThisExpr
    | 'true'                                 #TrueExpr
    | 'false'                                #FalseExpr
    | value=INTEGER                          #IntegerLiteral
    | name=ID                                #IdentifierExpr
    | expr '.' name=ID                       #FieldAccessExpr
    | expr '.' methodName=ID '(' argList? ')' #MethodCallExpr
    | expr '[' expr ']'                      #ArrayAccessExpr
    | name=ID '(' argList? ')'               #LocalMethodCallExpr
    | 'new' name=ID '[' expr ']'             #NewObjectArrayExpr
    ;

INTEGER     : [0-9]+ ;
ID          : [a-zA-Z_$][a-zA-Z_$0-9]* ;
WS          : [ \t\r\n]+ -> skip ;
LineComment : '//' ~[\r\n]* -> skip ;
Comment     : '/*' .*? '*/' -> skip ;
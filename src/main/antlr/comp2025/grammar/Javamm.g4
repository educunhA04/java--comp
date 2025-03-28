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
    : type name=ID ';'  // Keep original variable declaration format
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
    | 'int' '...' name=ID                   #VarargsParamDecl
    ;

returnDecl
    : 'return' expr ';'                     #ReturnStmt
    ;

type
    : 'int' '[' ']'                         #IntArrayType
    | 'int'                                 #IntType
    | 'boolean'                             #BooleanType
    | name=ID                               #ClassType
    ;

stmt
    : '{' stmt* '}'                         #BlockStmt
    | 'if' '(' expr ')' stmt ('else' stmt)? #IfStmt
    | 'while' '(' expr ')' stmt             #WhileStmt
    | expr ';'                              #ExprStmt
    | name=ID '=' expr ';'                  #AssignStmt
    | name=ID '[' expr ']' '=' expr ';'     #ArrayAssignStmt
    ;

argList
    : (expr (',' expr)*)?
    ;

expr
    : expr '&&' expr                        #LogicalAndExpr
    | expr ('<' | '>') expr                 #RelationalExpr
    | expr op=('*' | '/') expr              #MultiplicativeExpr
    | expr op=('+' | '-') expr              #AdditiveExpr
    | '!' expr                              #UnaryExpr
    | '(' expr ')'                          #ParenExpr
    | 'new' name=ID '(' ')'                 #NewClassExpr
    | 'new' 'int' '[' expr ']'              #NewArrayExpr
    | '[' (expr (',' expr)*)? ']'           #ArrayInitExpr
    | 'this'                                #ThisExpr
    | 'true'                                #TrueExpr
    | 'false'                               #FalseExpr
    | value=INTEGER                         #IntegerLiteral
    | name=ID                               #IdentifierExpr
    | expr '.' methodName=ID '(' argList? ')' #MethodCallExpr
    | expr '.' 'length'                     #LengthExpr
    | expr '[' expr ']'                     #ArrayAccessExpr
    | name=ID '(' argList? ')'              #LocalMethodCallExpr
    | 'new' name=ID '[' expr ']'            #NewObjectArrayExpr
    ;

INTEGER : [0-9]+ ;
ID      : [a-zA-Z_$][a-zA-Z_$0-9]* ;
WS      : [ \t\r\n]+ -> skip ;
LineComment : '//' ~[\r\n]* -> skip ;
Comment     : '/*' .*? '*/' -> skip ;
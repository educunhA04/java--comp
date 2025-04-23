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
    : 'public'? methodType name=ID '(' paramList? ')' '{' (varDecl | stmt)* returnStmt? '}' #NormalMethodDecl
    | 'public'? 'static' 'void' name=ID '(' mainArg1=ID '[' ']' mainArg2=ID ')' '{' (varDecl | stmt)* '}' #MainMethodDecl
    ;

methodType
    : type                                  #NormalType
    | 'void'                                #VoidType
    ;

paramList
    : paramDecl (',' paramDecl)*
    ;

paramDecl
    : type name=ID                          #NormalParamDecl
    | 'int' '...' name=ID                   #VarargsParamDecl
    ;

returnStmt
    : 'return' expr ';'                     #ReturnExprStmt
    | 'return' ';'                          #ReturnVoidStmt
    ;

type
    : 'int' '[' ']'                         #IntArrayType
    | 'int'                                 #IntType
    | 'boolean'                             #BooleanType
    | name=ID                               #ClassType
    | name=ID '[' ']'                       #ObjectArrayType
    ;

stmt
    : '{' stmt* '}'                         #BlockStmt
    | 'if' '(' expr ')' stmt ('else' stmt)? #IfStmt
    | 'while' '(' expr ')' stmt             #WhileStmt
    | expr ';'                              #ExprStmt
    | name=ID '=' expr ';'                  #AssignStmt
    | name=ID '[' expr ']' '=' expr ';'     #ArrayAssignStmt
    | 'return' expr ';'                     #StmtReturnExpr
    | 'return' ';'                          #StmtReturnVoid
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
    | 'new' name=ID '[' expr ']'            #NewObjectArrayExpr
    | '[' (expr (',' expr)*)? ']'           #ArrayInitExpr
    | 'this'                                #ThisExpr
    | 'true'                                #TrueExpr
    | 'false'                               #FalseExpr
    | value=INTEGER                         #IntegerLiteral
    | name=ID                               #IdentifierExpr
    | expr '.' methodName=ID '(' argList? ')' #MethodCallExpr
    | expr '.' name=ID                      #FieldAccessExpr
    | expr '[' expr ']'                     #ArrayAccessExpr
    | name=ID '(' argList? ')'              #LocalMethodCallExpr
    | expr '.' 'length'                     #LengthExpr
    ;

INTEGER : [0-9]+ ;
ID      : [a-zA-Z_$][a-zA-Z_$0-9]* ;
WS      : [ \t\r\n]+ -> skip ;
LineComment : '//' ~[\r\n]* -> skip ;
Comment     : '/*' .*? '*/' -> skip ;
### 자바의 예외 계층구조
![img.png](img.png)


### Checked Exception
컴파일러가 예외 처리 또는 예외 전파를 강제하는 예외
```Java
public void readFile(){
    FileReader reader = new FileReader("file.txt"); // FileNotFoundException 발생 가능
}
```
FileReader 생성자가 FileNotFoundException을 던지기 때문에, readFile() 메서드에서 예외 처리를 하지 않으면 컴파일 에러가 발생한다.

방법은 2가지 중에
1. 직접 처리
```Java
public void readFile(){
    try {
        FileReader reader = new FileReader("file.txt");
    } catch (FileNotFoundException e) {
        e.printStackTrace();
    }
}```
2. 호출한 쪽으로 예외를 전파한다.
```Java
public void readFile() throws FileNotFoundException {
    FileReader reader = new FileReader("file.txt");
}
이 방법은 readFile()을 호출한 쪽에서 예외 처리하거나 전파해야 한다.

### Unchecked Exception
컴파일러가 예외 처리 또는 예외 전파를 강제하지 않는 예외

```Java
public void divide(int a, int b){
    int result = a / b; // ArithmeticException 발생 가능
}
```
컴파일은 정상적으로 되지만, ArtihmeticException이 발생가능

여기서 알아야할 것은 Checked Exception도 실제 예외가 발생하는 시점은 런타임이다.
컴파일러는 예외의 처리 여부를 검사하는 것이지, 예외 자체를 미리 발생 시키는 것이 아니다.
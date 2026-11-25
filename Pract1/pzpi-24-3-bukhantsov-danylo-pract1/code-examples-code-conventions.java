=== F:\Danil\_Universities\Nure\3\1\Refactoring\pz\1\code\CommentContractJava.java ===
 1  /**
 2   * Перевіряє, чи можна повторити запит.
 3   *
 4   * <p>{@code canRetry(2)} дає true за ліміту 3.
 5   *
 6   * @param attemptsUsed кількість повторних спроб
 7   * @return {@code true}, якщо ліміт не вичерпано
 8   * @throws IllegalArgumentException для від’ємної кількості
 9   */
10  boolean canRetry(int attemptsUsed);

=== F:\Danil\_Universities\Nure\3\1\Refactoring\pz\1\code\CommentsJavaConvention.java ===
 1  //Погано
 2  // Додаємо одиницю.
 3  attemptsUsed++;
 4  //Добре
 5  // Ліміт рахує тільки повторні запити.
 6  attemptsUsed++;

=== F:\Danil\_Universities\Nure\3\1\Refactoring\pz\1\code\JavaExampleConclusions.java ===
 1  // Погано
 2  boolean check(int n) {
 3    if(n<0)throw new IllegalArgumentException();
 4    return n < maxRetries ? true : false;
 5  }
 6  // Гарно
 7  boolean canRetry(int attemptsUsed) {
 8    if (attemptsUsed < 0) {
 9      throw new IllegalArgumentException();
10    }
11    return attemptsUsed < maxRetries;
12  }

=== F:\Danil\_Universities\Nure\3\1\Refactoring\pz\1\code\NameConstantsConvention.java ===
 1  private static final int MAX_RETRIES = 3;
 2  
 3  static boolean canRetry(int attemptsUsed) {
 4    return attemptsUsed < MAX_RETRIES;
 5  }

=== F:\Danil\_Universities\Nure\3\1\Refactoring\pz\1\code\TDDJava.java ===
 1  @ParameterizedTest
 2  @CsvSource({"2,true", "3,false", "4,false"})
 3  void respectsLimit(int used, boolean expected) {
 4    RetryPolicy policy = new RetryPolicy(3);
 5    assertEquals(expected, policy.canRetry(used));
 6  }


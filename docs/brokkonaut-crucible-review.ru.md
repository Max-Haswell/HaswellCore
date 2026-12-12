# Ревью форка Brokkonaut/Crucible

Аудит выполнен 12 декабря 2026 года. Единственная ветка `master` сравнивалась с
`CrucibleMC/Crucible:staging` на HEAD `cd1de3dcd8131c5d813ee86f1a502ed9270daca0`.

| Ветка | Впереди / позади | Вывод |
|---|---:|---|
| `master` | 1 / 183 | FIFO-порядок задач планировщика при одинаковом тике запуска |

Коммит [`83eaf3bf`](https://github.com/Brokkonaut/Crucible/commit/83eaf3bf2992) меняет comparator
`CraftScheduler.pending`: при равном `getNextRun()` задачи упорядочиваются по `getTaskId()`, чтобы
выполнять их FIFO.

Такой же tie-breaker уже есть в
`src/main/java/org/bukkit/craftbukkit/v1_7_R4/scheduler/CraftScheduler.java`:

```java
int value = (int) (o1.getNextRun() - o2.getNextRun());
return value != 0 ? value : o1.getTaskId() - o2.getTaskId();
```

## Итог

Поведение уже реализовано локально, переносить нечего. Код не менялся.

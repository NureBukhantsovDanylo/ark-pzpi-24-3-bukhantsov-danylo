=== ./auto-repair-search-filters-after.ts ===
 1  if (specialization && specialization.length > 0) {
 2    const placeholders = specialization.map(
 3      (_, i) => `$${params.length + i + 1}`);
 4    params.push(...specialization);
 5    where.push(`s.name IN (${placeholders.join(', ')})`);
 6  }
 7  
 8  let workingDaysJoin = '';
 9  if (workingDays && workingDays.length > 0) {
10    const workingDaysPlaceholders = workingDays.map(
11      (_, i) => `$${params.length + i + 1}`);
12    params.push(...workingDays);
13    workingDaysJoin = `INNER JOIN (
14      SELECT autorepair_id
15      FROM Schedule_Workings
16      WHERE day_of_week IN (${workingDaysPlaceholders.join(', ')})
17      GROUP BY autorepair_id
18      HAVING COUNT(DISTINCT day_of_week) = ${workingDays.length}
19  ) filtered_sw ON a.autorepair_id = filtered_sw.autorepair_id`;
20  }

=== ./auto-repair-search-filters-before.ts ===
 1  if (specialization)
 2    if (specialization?.length > 0) {
 3      const placeholders = specialization.map(
 4        (_, i) => `$${params.length + i + 1}`);
 5      params.push(...specialization);
 6      where.push(`s.name IN (${placeholders.join(', ')})`);
 7    }
 8  
 9  let workingDaysJoin = '';
10  if (workingDays)
11    if (workingDays?.length > 0) {
12      const workingDaysPlaceholders = workingDays.map(
13        (_, i) => `$${params.length + i + 1}`);
14      params.push(...workingDays);
15      workingDaysJoin = `INNER JOIN (
16      SELECT autorepair_id
17      FROM Schedule_Workings
18      WHERE day_of_week IN (${workingDaysPlaceholders.join(', ')})
19      GROUP BY autorepair_id
20      HAVING COUNT(DISTINCT day_of_week) = ${workingDays.length}
21  ) filtered_sw ON a.autorepair_id = filtered_sw.autorepair_id`;
22    }

=== ./duplicate-client-check-after.ts ===
 1  if (findByEmailName.rows.length > 0) {
 2    const userId = user?.id;
 3    if (
 4      !userId ||
 5      !findByEmailName.rows.some(
 6        (row) => row.client_id == userId
 7      )
 8    ) {
 9      throw new ConflictException(
10        `Client with email "${dto.client_email}" ` +
11        `and name "${dto.client_name}" already exists`
12      );
13    }
14  
15    isNecessaryCreateClient = false;
16  }

=== ./duplicate-client-check-before.ts ===
 1  if (findByEmailName.rows.length > 0) {
 2    let isSameClientError = true;
 3    if (user?.id) {
 4      for (let i = 0; i < findByEmailName.rows.length; i++) {
 5        if (findByEmailName.rows[i].client_id == user.id) {
 6          isNecessaryCreateClient = false;
 7          isSameClientError = false;
 8        }
 9      }
10    }
11    if (isSameClientError)
12      throw new ConflictException(
13        `Client with email "${dto.client_email}" ` +
14        `and name "${dto.client_name}" already exists`
15      );
16  }

=== ./has-active-user-after.ts ===
 1  type User = { active: boolean };
 2  
 3  function hasActiveUser(users: readonly User[]): boolean {
 4    return users.some((user) => user.active);
 5  }

=== ./has-active-user-before.ts ===
 1  type User = { active: boolean };
 2  
 3  function hasActiveUser(users: readonly User[]): boolean {
 4    let found = false;
 5    for (const user of users) {
 6      if (user.active) {
 7        found = true;
 8      }
 9    }
10  
11    return found;
12  }

=== ./has-selected-days-after.ts ===
 1  function hasDays(days?: readonly number[]): boolean {
 2    return days !== undefined && days.length > 0;
 3  }

=== ./has-selected-days-before.ts ===
 1  function hasDays(days?: readonly number[]): boolean {
 2    if (days) {
 3      if (days.length > 0) {
 4        return true;
 5      }
 6    }
 7  
 8    return false;
 9  }

=== ./private-route-user-check-after.ts ===
 1  const checkUser = async () => {
 2    try {
 3      const userData = await getUser();
 4      if (userData && userData.id && userData.login) {
 5        setShowLoginModal(false);
 6      } else {
 7        navigate('/');
 8        setShowLoginModal(true);
 9      }
10    } catch {
11      navigate('/');
12      setShowLoginModal(true);
13    } finally {
14      setIsChecking(false);
15    }
16  };

=== ./private-route-user-check-before.ts ===
 1  const checkUser = async () => {
 2    try {
 3      const userData = await getUser();
 4      if (userData && userData.id && userData.login) {
 5        setShowLoginModal(false);
 6        setIsChecking(false);
 7      } else {
 8        navigate('/');
 9        setShowLoginModal(true);
10        setIsChecking(false);
11      }
12    } catch (error) {
13      navigate('/');
14      setShowLoginModal(true);
15      setIsChecking(false);
16    }
17  };


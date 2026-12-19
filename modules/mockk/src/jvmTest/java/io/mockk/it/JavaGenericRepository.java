package io.mockk.it;

/**
 * The shape of Spring Data's {@code CrudRepository}: the type variable of {@code save} is bounded by the one of
 * the interface.
 */
public interface JavaGenericRepository<T> {
    <S extends T> S save(S entity);

    T first();
}

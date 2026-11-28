# Hard-case catalog (fixed before the benchmark systems were written)

Every benchmark system must contain consumers that exercise the cases below.
Each case names the code shape and the read-set outcome a sound extractor must produce.

| ID  | Code shape in a listener                                              | Expected read-set outcome                         |
|-----|-----------------------------------------------------------------------|---------------------------------------------------|
| H1  | Direct accessor on the payload (`e.orderId()`)                         | exact path                                        |
| H2  | Nested record access (`e.customer().address().city()`)                 | exact leaf path                                   |
| H3  | Null check on an inner record (`if (e.discount() != null)`)            | exact path of the inner record                    |
| H4  | For-each loop over a list of records                                   | `items[].field` paths                             |
| H5  | Stream or lambda over a list                                           | list read wholesale (`items.*`)                   |
| H6  | Enum used in an exhaustive `switch`                                    | exact enum path                                   |
| H7  | Generic `Map<String,String>` lookup                                    | map path (leaf)                                   |
| H8  | Payload sub-record passed to a library (`audit.log(e.customer())`)     | sub-record read wholesale                         |
| H9  | Reflection-based mapping (`mapper.convertValue(e, Map.class)`)         | whole payload wholesale (`*`)                     |
| H10 | Read through an application helper class (interprocedural)            | paths read inside the helper                      |
| H11 | Read through an interface implemented in the application (dispatch)   | paths read by every implementation                |
| H12 | Value stored in a field of another object, read later                 | escaped record wholesale; escaped scalar exact    |
| H13 | Field read only to compute a derived value that is then discarded     | exact path (over-approximation accepted)          |
| H14 | String concatenation with a scalar and with a record                  | scalar exact; record wholesale                    |
| H15 | List size / emptiness check only                                      | exact list path                                   |

Payload encoding: JSON bound by Jackson to Java records, with
`FAIL_ON_UNKNOWN_PROPERTIES = false` (tolerant decoding).
Side effects go through collaborator interfaces (repositories, publishers, audit logs)
injected by constructor, as in Spring constructor injection.

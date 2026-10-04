import random
from app.debt import simplify_greedy, simplify_optimal
from app.money import split_equal

def random_net(n, rng):
    vals = [rng.randint(-10000, 10000) for _ in range(n - 1)]
    vals.append(-sum(vals))
    return {i: v for i, v in enumerate(vals)}

def settle(net, txs):
    net = dict(net)
    for d, c, a in txs:
        assert a > 0
        net[d] += a
        net[c] -= a
    return net

def test_split_equal_conserves_money():
    shares = split_equal(10000, ["c", "a", "b"])
    assert sum(shares.values()) == 10000
    assert shares["a"] == 3334 and shares["b"] == 3333

def test_simple_case():
    txs = simplify_greedy({"A": 3000, "B": -1000, "C": -2000})
    assert sorted(txs) == [("B", "A", 1000), ("C", "A", 2000)]

def test_properties():
    rng = random.Random(42)
    for _ in range(200):
        n = rng.randint(2, 10)
        net = random_net(n, rng)
        g = simplify_greedy(net)
        o = simplify_optimal(net)
        assert all(v == 0 for v in settle(net, g).values())
        assert all(v == 0 for v in settle(net, o).values())
        assert len(g) <= n - 1
        assert len(o) <= len(g)

def test_optimal_beats_greedy_sometimes():
    # two independent pairs: optimal needs 2 txs
    net = {"A": 5, "B": -5, "C": 7, "D": -7}
    assert len(simplify_optimal(net)) == 2
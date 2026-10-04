import heapq

def simplify_greedy(net: dict) -> list[tuple]:
    creditors = [(-v, k) for k, v in net.items() if v > 0]
    debtors = [(v, k) for k, v in net.items() if v < 0]
    heapq.heapify(creditors)
    heapq.heapify(debtors)
    out = []
    while creditors and debtors:
        c_neg, c = heapq.heappop(creditors)
        d_neg, d = heapq.heappop(debtors)
        credit, debt = -c_neg, -d_neg
        amt = min(credit, debt)
        out.append((d, c, amt))
        if credit > amt:
            heapq.heappush(creditors, (-(credit - amt), c))
        if debt > amt:
            heapq.heappush(debtors, (-(debt - amt), d))
    return out


def simplify_optimal(net: dict, max_n: int = 16) -> list[tuple]:
    people = sorted(((k, v) for k, v in net.items() if v != 0), key=lambda kv: str(kv[0]))
    n = len(people)
    if n == 0:
        return []
    if n > max_n:
        return simplify_greedy(net)

    size = 1 << n
    sums = [0] * size
    for mask in range(1, size):
        low = (mask & -mask).bit_length() - 1
        sums[mask] = sums[mask & (mask - 1)] + people[low][1]

    dp = [0] * size
    choice = [0] * size     
    for mask in range(1, size):
        best, best_i = -1, 0
        for i in range(n):
            if mask >> i & 1 and dp[mask ^ (1 << i)] > best:
                best, best_i = dp[mask ^ (1 << i)], i
        dp[mask] = best + (1 if sums[mask] == 0 else 0)
        choice[mask] = best_i

    order, mask = [], size - 1
    while mask:
        i = choice[mask]
        order.append(i)
        mask ^= 1 << i
    order.reverse()

    groups, cur, run = [], [], 0
    for i in order:
        cur.append(i)
        run += people[i][1]
        if run == 0:
            groups.append(cur)
            cur = []

    txs = []
    for g in groups:
        txs += simplify_greedy({people[i][0]: people[i][1] for i in g})
    return txs
"""blind.py prepare scenes.csv | blind.py score votes.csv"""
import csv,random,sys,collections,shutil,pathlib
rng=random.Random(761)
rows=list(csv.DictReader(open(sys.argv[2])))
if sys.argv[1]=="prepare":
    with open("private-key.csv","w") as key,open("votes.csv","w") as votes:
        k=csv.writer(key);v=csv.writer(votes)
        k.writerow(["id","scene","category","candidate"])
        v.writerow(["id","rater","vote"])
        rng.shuffle(rows)
        for i,r in enumerate(rows):
            sides=["candidate","baseline"];rng.shuffle(sides)
            k.writerow([i,r["scene"],r["category"],"AB"[sides.index("candidate")]])
            for letter,field in zip("AB",sides):
                shutil.copyfile(r[field],f"{i}-{letter}.png")
            v.writerow([i,"",""])
else:
    key={r["id"]:r for r in csv.DictReader(open("private-key.csv"))}
    groups=collections.defaultdict(lambda:collections.defaultdict(list))
    seen=set()
    for r in rows:
        k=key[r["id"]];vote=r["vote"]
        pair=(r["id"],r["rater"])
        if not pair[1] or pair in seen or vote not in ["A","B","tie"]:raise ValueError(pair)
        seen.add(pair)
        groups[(k.get("baseline","legacy"),k["category"])][k["scene"]].append(0 if vote=="tie" else 1 if vote==k["candidate"] else -1)
    for category,scenes in groups.items():
        data=list(scenes.values())
        votes=sum(data,[]);ci=[]
        for i in range(2000):
            x=sum(rng.choices(data,k=len(data)),[])
            n=len(x)-x.count(0)
            if n:ci.append(x.count(1)/n)
        ci.sort()
        print(category,"win/tie/loss",*[votes.count(i) for i in (1,0,-1)],"95% CI decisive", [ci[int(len(ci)*q)] for q in (0.025,0.975)] if ci else None)

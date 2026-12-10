# Translates emu.Arm.run() bytecode (javap -p -c output in run.txt) to C++. Output: arm_gen.inc
import re,sys
lines=open('../tc/run.txt').read().split('\n')
# cut run() body
body=[]
for l in lines[1:]:
    if l.strip().startswith('Exception table'):break
    body.append(l)
ins=[]  # (off, op, arg, comment)
i=0
sw={}
cur=None
while i<len(body):
    l=body[i]
    m=re.match(r'\s+(\d+):\s+(\w+)\s*(.*)$',l)
    if m and m.group(2) not in ('tableswitch','lookupswitch') :
        a=m.group(3); c=''
        if '//' in a: a,c=a.split('//',1)
        ins.append([int(m.group(1)),m.group(2),a.strip().rstrip(','),c.strip()])
    elif m:
        off=int(m.group(1)); i+=1; cases=[];default=None
        while True:
            l=body[i]
            mm=re.match(r'\s+(\d+|default):\s+(\d+)',l)
            if mm:
                if mm.group(1)=='default': default=int(mm.group(2))
                else: cases.append((int(mm.group(1)),int(mm.group(2))))
            if 'default' in l: break
            i+=1
        ins.append([off,m.group(2),(cases,default),''])
    i+=1
ins=[x for x in ins if not (4633<=x[0]<4701)]
offs=[x[0] for x in ins]
idx={o:k for k,o in enumerate(offs)}
out=[]
def E(s):out.append(s)
states={0:[]}
refloc={}
def ctype(t):return {'i':'int32_t','l':'int64_t'}[t]
# detect throw sites
def throw_site(k):
    # returns (end_k, fmt, args) if ins[k] is 'new RuntimeException'
    j=k; fmt='';args=[];pend=None
    while ins[j][1]!='athrow':
        op,a,c=ins[j][1],ins[j][2],ins[j][3]
        if op=='ldc' and c.startswith('String'): fmt+=c[len('String '):].replace('%','%%').replace('"','\\"')
        elif op=='iload' or op=='iload_3': pend='i'+(a if op=='iload' else '3')
        elif op=='aload_1' : pass
        elif op=='invokestatic' and 'hex' in c: fmt+='%x'; args.append(pend)
        j+=1
    return j,fmt,args
k=0
skip_until=-1
HDR_DONE=False
for k,(off,op,a,c) in enumerate(ins):
    if k<skip_until: continue
    st=list(states.get(off,[]) if off in states else (cur if cur is not None else []))
    if off in states: st=list(states[off])
    E(f'L{off}:;')
    def push(t,name=None):
        n=len(st)
        if t=='a': st.append(('a',name))
        else: st.append((t,('s' if t=='i' else 't')+str(n)))
        return st[-1][1]
    def pop():return st.pop()
    def tgt(o):
        if o in states:
            if states[o]!=st: print('MISMATCH',off,o,states[o],st,file=sys.stderr)
        else: states[o]=list(st)
    fall=True
    if op=='aload_0': push('a','THIS')
    elif op in('aload_1','aload_2'): push('a',refloc[int(op[-1])])
    elif op in('astore_1','astore_2'): refloc[int(op[-1])]=pop()[1]
    elif op=='getfield':
        f=c.split(':')[0].split()[-1]; pop()
        if f=='r' : push('a','R')
        elif f=='m': push('a','M')
        elif f=='host': push('a','HOST')
        elif f=='icount': n=push('l'); E(f'{n}=x->icount;')
        else: n=push('i'); E(f'{n}=x->{f};')
    elif op=='putfield':
        f=c.split(':')[0].split()[-1]; v=pop(); pop()
        if f in('c','v'): E(f'x->{f}=({v[1]}!=0);')
        else: E(f'x->{f}={v[1]};')
    elif op=='getstatic': push('a','BITS')
    elif op=='dup':
        t=st[-1]
        if t[0]=='a': st.append(t)
        else: n=push(t[0]); E(f'{n}={t[1]};')
    elif op in('iconst_m1','iconst_0','iconst_1','iconst_2','iconst_3','iconst_4','iconst_5'):
        v=op.split('_')[1]; v='-1' if v=='m1' else v; n=push('i'); E(f'{n}={v};')
    elif op in('lconst_0','lconst_1'): n=push('l'); E(f'{n}={op[-1]};')
    elif op in('bipush','sipush'): n=push('i'); E(f'{n}={a};')
    elif op=='ldc': 
        n=push('i'); v=c.split()[-1]; E(f'{n}=(int32_t){v}u;' if not v.startswith('-') else f'{n}={v};')
    elif op=='ldc2_w': n=push('l'); v=c.split()[-1].rstrip('l'); E(f'{n}={v}LL;')
    elif op in('iload','lload'):
        t='i' if op=='iload' else 'l'; n=push(t); E(f'{n}={t}{a};')
    elif op=='iload_3': n=push('i'); E(f'{n}=i3;')
    elif op in('istore','lstore'):
        t='i' if op=='istore' else 'l'; v=pop(); E(f'{t}{a}={v[1]};')
    elif op=='istore_3': v=pop(); E(f'i3={v[1]};')
    elif op=='iinc':
        n,d=a.split(','); E(f'i{n.strip()}=(int32_t)((uint32_t)i{n.strip()}+(uint32_t)({d.strip()}));')
    elif op in('iadd','isub','imul','iand','ior','ixor'):
        b=pop();aa=pop();n=push('i'); o={'iadd':'+','isub':'-','imul':'*','iand':'&','ior':'|','ixor':'^'}[op]
        E(f'{n}=(int32_t)((uint32_t){aa[1]}{o}(uint32_t){b[1]});')
    elif op in('ishl','ishr','iushr'):
        b=pop();aa=pop();n=push('i')
        if op=='ishl':E(f'{n}=(int32_t)((uint32_t){aa[1]}<<({b[1]}&31));')
        elif op=='ishr':E(f'{n}={aa[1]}>>({b[1]}&31);')
        else:E(f'{n}=(int32_t)((uint32_t){aa[1]}>>({b[1]}&31));')
    elif op=='ineg': v=pop();n=push('i');E(f'{n}=(int32_t)(0u-(uint32_t){v[1]});')
    elif op in('ladd','lsub','lmul','land','lor'):
        b=pop();aa=pop();n=push('l');o={'ladd':'+','lsub':'-','lmul':'*','land':'&','lor':'|'}[op]
        E(f'{n}=(int64_t)((uint64_t){aa[1]}{o}(uint64_t){b[1]});')
    elif op in('lshl','lshr','lushr'):
        b=pop();aa=pop();n=push('l')
        if op=='lshl':E(f'{n}=(int64_t)((uint64_t){aa[1]}<<({b[1]}&63));')
        elif op=='lshr':E(f'{n}={aa[1]}>>({b[1]}&63);')
        else:E(f'{n}=(int64_t)((uint64_t){aa[1]}>>({b[1]}&63));')
    elif op=='lcmp':
        b=pop();aa=pop();n=push('i');E(f'{n}=({aa[1]}>{b[1]})-({aa[1]}<{b[1]});')
    elif op=='i2l': v=pop();n=push('l');E(f'{n}={v[1]};')
    elif op=='l2i': v=pop();n=push('i');E(f'{n}=(int32_t){v[1]};')
    elif op=='i2s': v=pop();n=push('i');E(f'{n}=(int16_t){v[1]};')
    elif op=='i2b': v=pop();n=push('i');E(f'{n}=(int8_t){v[1]};')
    elif op=='iaload':
        idxv=pop();arr=pop()[1];n=push('i')
        if arr=='M': E(f'if((uint32_t){idxv[1]}>=x->mw) goto fault; {n}=M[{idxv[1]}];')
        else: E(f'if((uint32_t){idxv[1]}>=16u) goto fault; {n}=R[{idxv[1]}];')
    elif op=='baload':
        idxv=pop();pop();n=push('i');E(f'{n}=BITS[{idxv[1]}];')
    elif op=='iastore':
        v=pop();idxv=pop();arr=pop()[1]
        if arr=='M': E(f'if((uint32_t){idxv[1]}>=x->mw) goto fault; M[{idxv[1]}]={v[1]};')
        else: E(f'if((uint32_t){idxv[1]}>=16u) goto fault; R[{idxv[1]}]={v[1]};')
    elif op in('ifeq','ifne','iflt','ifge','ifgt','ifle'):
        v=pop();cm={'ifeq':'==','ifne':'!=','iflt':'<','ifge':'>=','ifgt':'>','ifle':'<='}[op]
        t=int(a);tgt(t);E(f'if({v[1]}{cm}0) goto L{t};')
    elif op.startswith('if_icmp'):
        b=pop();aa=pop();cm={'eq':'==','ne':'!=','lt':'<','ge':'>=','gt':'>','le':'<='}[op[7:]]
        t=int(a);tgt(t);E(f'if({aa[1]}{cm}{b[1]}) goto L{t};')
    elif op=='goto':
        t=int(a);tgt(t);E(f'goto L{t};');fall=False
    elif op in('tableswitch','lookupswitch'):
        v=pop();cases,d=a
        E(f'switch({v[1]}){{')
        for cv,t in cases: tgt(t);E(f' case {cv}: goto L{t};')
        tgt(d);E(f' default: goto L{d};}}');fall=False
    elif op=='invokevirtual':
        mname=c.split('Method ')[1].split(':')[0]
        if mname=='getCpsr': pop();n=push('i');E(f'{n}=cpsr(x);')
        elif mname=='setFlags': v=pop();pop();E(f'setFlags(x,{v[1]});')
        elif mname in('rd32','rd16','rd8'):
            v=pop();pop();n=push('i');E(f'{n}={mname}(x,{v[1]}); if(x->bad) goto fault;')
        elif mname in('wr32','wr16','wr8'):
            v2=pop();v1=pop();pop();E(f'{mname}(x,{v1[1]},{v2[1]}); if(x->bad) goto fault;')
        else: raise Exception('invokevirtual '+mname)
    elif op=='invokeinterface':
        v=pop();pop()
        E(f'*trapId={v[1]}; return 1;')
        E(f'RESUME_AFTER_TRAP:;')
    elif op=='new':
        j,fmt,args=throw_site(k)
        # pop already-pushed? stack at this point is empty for throw sites
        E('{ char* mp=x->msg; snprintf(mp,sizeof(x->msg),"%s",""); '+f'snprintf(x->msg,sizeof(x->msg),"{fmt}"'+''.join(','+a_ for a_ in args)+'); return 3; }')
        skip_until=j+1;fall=False
    elif op=='return':
        E('return 0;');fall=False
    elif op=='athrow': fall=False
    else: raise Exception('op '+op+' at '+str(off))
    if fall:
        nxt=offs[k+1] if k+1<len(offs) else None
        if nxt is not None: tgt(nxt) if nxt not in states else None
        cur=st
    else: cur=None
    # state for next if no recorded
    if k+1<len(offs) and offs[k+1] not in states and cur is not None: states[offs[k+1]]=list(cur)
    if k+1<len(offs) and offs[k+1] in states and not fall: pass
# vars
vs=set()
for s in out:
    for m_ in re.finditer(r'\b([ilst])(\d+)\b',s): pass
decl=set(re.findall(r'\b(i\d+|l\d+)\b',' '.join(out)))
sdecl=set(re.findall(r'\b(s\d+)\b',' '.join(out)))
tdecl=set(re.findall(r'\b(t\d+)\b',' '.join(out)))
res=[]
res.append('// GENERATED by gen.py from emu/Arm.run() — do not edit')
res.append('int arm_run_impl(ArmCtx* x, int* trapId, int resume){')
res.append('int32_t *R=x->r,*M=x->m; void* THIS=0; (void)THIS;')
ints=sorted([d for d in decl if d[0]=='i']|set() if False else [d for d in decl if d[0]=='i'])
res.append('int32_t '+','.join(ints+sorted(sdecl))+';' )
res.append('int64_t '+','.join(sorted([d for d in decl if d[0]=='l']+list(tdecl)))+';')
res.append('(void)i3;')
res.append('if(resume==1){ l4=0; goto RESUME_AFTER_TRAP2; } if(resume==2){ i3=R[15]; l4=0; goto L18; }')
res.extend(out)
res.append('fault: x->bad=0; x->lastPc=i3; R[15]=i3; x->icount+=l4; snprintf(x->msg,sizeof(x->msg),"memory fault at pc=%x lr=%x",(unsigned)i3,(unsigned)R[14]); return 3;')
open('arm_gen.inc','w').write('\n'.join(res).replace('L18:;','L18:; if(--x->budget<0){R[15]=i3;x->icount+=l4;return 2;}').replace('RESUME_AFTER_TRAP:;','RESUME_AFTER_TRAP2:;')+'\n}\n')
print(len(out),'lines')

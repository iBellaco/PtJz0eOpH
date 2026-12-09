#!/usr/bin/env python3
"""Refresh the champion and lane builds from the user-maintained item catalog."""
import argparse, json, re
from build_coaching import PROFILES, overview, element
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
RAW = ROOT / 'app/src/main/res/raw'
LANES = {'TOP':'Línea de Barón','JUNGLE':'Jungla','MID':'Línea Central','ADC':'Línea de Dragón','SUPPORT':'Soporte'}
PT_LANES = {'TOP':'Rota do Barão (Topo)','JUNGLE':'Selva','MID':'Rota do Meio','ADC':'Rota do Dragão (Duo)','SUPPORT':'Suporte'}
# Champion-specific corrections prompted by the updated effects/statistics, not a universal template.
OVERRIDES = {
 'aatrox':['Eclipse','Cuchilla negra','Baile de la muerte'],
 'akali':['Orbe infinito','Creagrietas','Sombrero mortal de Rabadon'],
 'ekko':['Perdición del liche','Orbe infinito','Sombrero mortal de Rabadon'],
 'evelynn':['Orbe infinito','Perdición del liche','Sombrero mortal de Rabadon'],
 'fizz':['Perdición del liche','Orbe infinito','Sombrero mortal de Rabadon'],
 'jhin':['Filo Infinito','Recaudadora','Cañón de Fuego Rápido'],
 'caitlyn':['Filo Infinito','Cañón de Fuego Rápido','Recuerdos de Lord Dominik'],
 'jinx':['Flechas de los Yun Tal','Huracán de Runaan','Filo Infinito'],
 'lucian':['Segador de esencia','Filoveloz de Navori','Filo Infinito'],
 'miss_fortune':['Segador de esencia','Recaudadora','Filo Infinito'],
 'xayah':['Flechas de los Yun Tal','Filoveloz de Navori','Filo Infinito'],
 'yunara':['Flechas de los Yun Tal','Huracán de Runaan','Filo Infinito'],
 'zeri':['Flechas de los Yun Tal','Huracán de Runaan','Filo Infinito'],
 'tristana':['Flechas de los Yun Tal','Filoveloz de Navori','Filo Infinito'],
 'sivir':['Flechas de los Yun Tal','Filoveloz de Navori','Filo Infinito'],
 'kalista':['Hoja del rey arruinado','Huracán de Runaan','Verdugo de Krakens'],
 'kindred':['Hoja del rey arruinado','Verdugo de Krakens','El final'],
 'amumu':['Tormento de Liandry','Égida de fuego solar','Coraza dual purpúrea'],
 'malphite':['Guantelete de hielo','Égida de fuego solar','Coraza dual purpúrea'],
 'reksai':['Fuerza de trinidad','Cuchilla negra','Baile de la muerte'],
 'karma':['Eco de Luden','Orbe infinito','Sombrero mortal de Rabadon'],
 'seraphine':['Cetro de cristal de Rylai','Eco de Luden','Sombrero mortal de Rabadon'],
 'zilean':['Eco de Luden','Orbe infinito','Sombrero mortal de Rabadon'],
}

# Portuguese translations for the patch-specific tactical advice kept in the
# champion source data.  Keeping these in the generator prevents a future
# catalog refresh from reintroducing Spanish into generated draft coaching.
PATCH_ADVICE_TRANSLATIONS = {
 'Su vida y regeneración de maná base bajaron en 7.3h. Juega por control de zona y castigo seguro; conserva maná con H2 antes de una rotación larga y evita intercambios extendidos sin una salida clara.': 'A vida e a regeneração de mana base diminuíram na 7.3h. Jogue pelo controle de área e por um poke seguro; conserve mana com H2 antes de uma rotação longa e evite trocas prolongadas sem uma rota de fuga clara.',
 'El hostigamiento de H1 y la frecuencia de H3 mejoraron en 7.3h. Presiona desde una distancia segura y guarda Polimorfia (H2) para el asesino que amenace a tu tirador.': 'O poke de H1 e a frequência de H3 melhoraram na 7.3h. Pressione de uma distância segura e guarde Polimorfia (H2) para o assassino que ameaçar seu atirador.',
 'Golpe Absorbente (H1) otorga más cargas por súbdito en 7.3h. Prioriza cargas seguras sin perder vida por un súbdito disputado y convierte la ventaja en presión de demolición.': 'Golpe Absorvente (H1) concede mais acúmulos por tropa na 7.3h. Priorize acúmulos seguros sem perder vida por uma tropa disputada e transforme a vantagem em pressão para derrubar torres.',
 'Tiene más daño de ataque base, pero menos crecimiento de AD y una bonificación de H4 más contenida en 7.3h. Prioriza rutas limpias, aterrizajes con cobertura y guarda H2 para la primera respuesta tras caer.': 'Ele tem mais dano de ataque básico, mas menor crescimento de AD e um bônus de H4 mais contido na 7.3h. Priorize rotas limpas, ganks com cobertura e guarde H2 para a primeira resposta após aterrissar.',
 'La probabilidad de crítico de su pasiva y la velocidad de ataque de H1 mejoraron en 7.3h. Mantén distancia, acumula ataques desde cobertura y no alargues el duelo cuando termine la ventana potenciada.': 'A chance de acerto crítico da passiva e a velocidade de ataque de H1 melhoraram na 7.3h. Mantenha distância, acumule ataques a partir de uma posição protegida e não prolongue o duelo quando a janela fortalecida terminar.',
}

def read(path): return json.loads(path.read_text())
def output(path, value, check):
    if path.name == 'translations_pt.json': value=dict(sorted(value.items()))
    text=json.dumps(value,ensure_ascii=False,indent=2)+'\n'
    if check:
        assert path.read_text()==text, f'Outdated generated data: {path.relative_to(ROOT)}'
    else: path.write_text(text)

def main(check=False):
    source=(ROOT/'app/src/main/java/com/example/data/WildRiftItemsData.kt').read_text()
    items={}
    for block in source.split('WildRiftItem(')[1:]:
        fields={key:json.loads('"'+value+'"') for key,value in re.findall(r'(\w+)\s*=\s*"((?:\\.|[^"\\])*)"',block.split('\n        ),')[0])}
        if 'name' in fields: items[fields['name']]=fields
    builds=read(ASSETS/'champions_creator_builds.json')
    paths=[RAW/f'champions_part{i}.json' for i in (1,2)]
    parts=[read(p) for p in paths]; champions={c['id']:c for part in parts for c in part}
    assert len(champions)==144 and len(builds)==304
    assert set(PROFILES)==set(champions), 'Every champion needs an authored coaching profile'
    translations=read(ASSETS/'translations_pt.json')
    phrases=read(ASSETS/'build_catalog_translations_pt.json')
    # Remove the previous generated advice before replacing it; never leave stale bilingual variants.
    for key in list(translations):
        if any(key.startswith('Diagnóstico del error/situación: '+c['name']+' · ') for c in champions.values()):
            del translations[key]
    by_lane={}
    rune_templates={r['runeName']:dict(r) for b in builds for r in b['coreRunes']}
    for build in builds:
        champ=champions[build['championId']]
        lane=next(k for k,v in LANES.items() if build['role'].split(' (')[0]==v)
        # Support income and flex identity take precedence over damage builds.
        if champ['id'] in OVERRIDES and lane!='SUPPORT':
            build['coreItems']=OVERRIDES[champ['id']][:]
        core=build['coreItems']
        situational=[i for i in build['situationalItems'] if i not in core]
        # Conditional alternatives, not a blanket replacement of every lane build.
        balance_alternatives = []
        if champ['id'] == 'miss_fortune' and lane == 'ADC':
            balance_alternatives.append('Filo fantasmal de Youmuu')
        if champ['id'] in ('camille', 'nasus', 'jax', 'wukong') and lane in ('TOP', 'JUNGLE'):
            balance_alternatives.append('Desgarrador divino')
        if champ['id'] in ('ashe', 'tristana', 'xayah') and lane == 'ADC':
            balance_alternatives.append('Dardos rastreademonios')
        for name in balance_alternatives:
            if name not in core + situational:
                situational.append(name)
        # Move displaced core items to conditional alternatives, retaining the user's options.
        old=next((b for b in champ.get('builds',[]) if b['role'].upper()==lane),{})
        alternatives=old.get('coreItems',[])+champ.get('situationalItems',[])
        for name in alternatives:
            if len(situational)>=4: break
            if name not in core+ situational and name in items: situational.append(name)

        # Always keep full items from the local catalog. Add matchup tools that
        # cover common draft states so users can answer healing, shields and
        # high-resistance frontlines without falling back to components.
        catalog_tools=[]
        if lane=='SUPPORT':
            catalog_tools += ['Tridente de Oceánida', 'Morellonomicón']
        elif champ.get('damageType') == 'MAGIC':
            catalog_tools += ['Tridente de Oceánida', 'Morellonomicón', 'Bastón del Vacío']
        elif champ.get('damageType') == 'PHYSICAL':
            catalog_tools += ['Colmillo de serpiente', 'Recuerdos de Lord Dominik']
            if champ.get('isRanged'):
                catalog_tools += ['Puñal de Statikk']
        if champ.get('isFrontline') or lane in ('TOP','JUNGLE','SUPPORT'):
            catalog_tools += ['Malla de espinas', 'Fuerza de la naturaleza']
        if lane == 'SUPPORT' and 'Medallón de los Solari de Hierro' not in core + situational:
            catalog_tools += ['Medallón de los Solari de Hierro']
        for name in catalog_tools:
            if name in items and name not in core + situational:
                situational.append(name)
        build['situationalItems']=situational
        build['creatorName']='Coach (Criterio Táctico)'
        def localized(name):
            item=items.get(name,{})
            return phrases.get(name,item.get('namePt') or translations.get(name,name))
        def advice(name,kind):
            es=element(champ,LANES[lane],name,kind)
            pt=element(champ,PT_LANES[lane],name,kind,True,localized(name))
            if es: translations[es]=pt
            return es
        def entry(name,situational=False):
            assert name in items,(champ['id'],name)
            return {'itemName':name,'description':advice(name,'item')}
        build['coachAdvice']=overview(champ,lane,LANES[lane],translations)
        translations[build['coachAdvice']]=overview(champ,lane,PT_LANES[lane],translations,True)
        role_pt=PT_LANES[lane]+(' (Flex)' if '(Flex)' in build['role'] else '')
        translations[f"Línea: {build['role']} • Análisis del coach"]=f"Rota: {role_pt} • Análise do coach"
        if champ['id']=='syndra':
            build['coreRunes']=[dict(rune_templates['Golpe Bajo']) if r['runeName']=='Impacto Repentino' else r for r in build['coreRunes']]
        for field,kind,key in [('coreRunes','rune','runeName'),('situationalRunes','rune','runeName'),('coreSpells','spell','spellName'),('situationalSpells','spell','spellName')]:
            for choice in build[field]: choice['description']=advice(choice[key],kind)
        build['runes']=', '.join(r['runeName'] for r in build['coreRunes'])
        build['coreItemsWithDesc']=[entry(n) for n in core]
        build['situationalItemsWithDesc']=[entry(n,True) for n in situational]
        for key in ['bootsT2Item','bootsT3Item']:
            if build.get(key): build[key]=entry(build[key]['itemName'])
        # Conditional boot reasons and valid rune/spell substitution groups remain authoritative.
        by_lane[(champ['id'],lane)]=build
    for champ in champions.values():
        for lane in [champ['primaryRole']]+champ['secondaryRoles']:
            build=by_lane[(champ['id'],lane)]
            raw=next((b for b in champ.get('builds',[]) if b['role'].upper()==lane),None)
            assert raw is not None,(champ['id'],lane)
            raw.update(coreItems=build['coreItems'],items=build['coreItems'],situationalItems=build['situationalItems'],runes=build['runes'])
        primary=by_lane[(champ['id'],champ['primaryRole'])]
        champ['coreItems']=primary['coreItems']; champ['situationalItems']=primary['situationalItems']
        champ['coreItemsIcons']=[items[n].get('iconUrl','') for n in champ['coreItems']]
        champ['situationalItemsIcons']=[items[n].get('iconUrl','') for n in champ['situationalItems']]
    translations.update(PATCH_ADVICE_TRANSLATIONS)
    translations.update({'CRITERIO COACH':'CRITÉRIO COACH','Análisis del coach':'Análise do coach','Criterio del coach':'Critério do coach','Coach (Criterio Táctico)':'Coach (Critério Tático)'})
    translations['Criterio del coach • Coach (Criterio Táctico)']='Critério do coach • Coach (Critério Tático)'
    for lane, label in LANES.items():
        translations[f'Línea: {label} • Análisis del coach']=f'Rota: {PT_LANES[lane]} • Análise do coach'
    output(ASSETS/'champions_creator_builds.json',builds,check)
    output(ASSETS/'translations_pt.json',translations,check)
    for path,part in zip(paths,parts): output(path,part,check)
    print('BUILD_REFRESH: 144 champions, 304 lane builds; catalog-backed effects and bilingual champion-specific advice')

if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--check',action='store_true');main(parser.parse_args().check)
